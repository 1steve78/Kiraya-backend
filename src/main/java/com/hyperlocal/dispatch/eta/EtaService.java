package com.hyperlocal.dispatch.eta;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hyperlocal.common.model.Location;
import com.hyperlocal.dispatch.dto.CustomerLocationBroadcast;
import com.hyperlocal.dispatch.entity.DeliveryPartner;
import com.hyperlocal.order.entity.Order;
import com.hyperlocal.order.enums.OrderStatus;
import com.hyperlocal.order.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Service to orchestrate route calculation, ETA calculation, Redis caching,
 * and WebSocket broadcasting to authorized tracking customers.
 */
@Service
public class EtaService {

    private static final Logger log = LoggerFactory.getLogger(EtaService.class);

    private static final String ETA_KEY_PREFIX = "delivery:";
    private static final String ETA_KEY_SUFFIX = ":eta";
    private static final Duration DEFAULT_ETA_CACHE_TTL = Duration.ofMinutes(5);

    private final DirectionsService directionsService;
    private final EtaCalculator etaCalculator;
    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final SimpMessagingTemplate messagingTemplate;
    private final OrderRepository orderRepository;

    @Value("${dispatch.eta.cache-ttl-seconds:300}")
    private long cacheTtlSeconds = 300;

    public EtaService(
            DirectionsService directionsService,
            EtaCalculator etaCalculator,
            StringRedisTemplate redisTemplate,
            ObjectMapper objectMapper,
            SimpMessagingTemplate messagingTemplate,
            OrderRepository orderRepository
    ) {
        this.directionsService = directionsService;
        this.etaCalculator = etaCalculator;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        this.messagingTemplate = messagingTemplate;
        this.orderRepository = orderRepository;
    }

    public String buildEtaKey(Long deliveryId) {
        return ETA_KEY_PREFIX + deliveryId + ETA_KEY_SUFFIX;
    }

    /**
     * Calculates ETA for an order given the current delivery partner coordinates.
     */
    public EtaResponse calculateEta(Order order, double partnerLat, double partnerLng) {
        if (order == null) {
            throw new IllegalArgumentException("Order cannot be null");
        }

        Long deliveryId = order.getId();
        OrderStatus status = order.getStatus();

        if (status == OrderStatus.DELIVERED) {
            Instant now = Instant.now();
            EtaResponse response = new EtaResponse(deliveryId, 0, now, now, 0.0, 0L, status.name());
            cacheEta(deliveryId, response);
            return response;
        }

        // Determine destination: Customer drop-off address coordinates
        double destLat = order.getDeliveryLatitude() != null ? order.getDeliveryLatitude() : 12.9785;
        double destLng = order.getDeliveryLongitude() != null ? order.getDeliveryLongitude() : 77.6060;

        // Obtain route metrics
        DirectionsService.RouteMetrics route = directionsService.getRoute(partnerLat, partnerLng, destLat, destLng);

        // Calculate arrival time
        Instant now = Instant.now();
        EtaCalculator.CalculatedEta calculated = etaCalculator.calculate(route.durationSeconds(), status, now);

        EtaResponse response = new EtaResponse(
                deliveryId,
                calculated.etaMinutes(),
                calculated.estimatedArrival(),
                calculated.calculatedAt(),
                route.distanceMeters(),
                route.durationSeconds(),
                status != null ? status.name() : null
        );

        // Cache in Redis
        cacheEta(deliveryId, response);

        return response;
    }

    /**
     * Calculates and broadcasts ETA update over WebSocket.
     */
    public EtaResponse calculateAndPublishEta(Order order, double partnerLat, double partnerLng) {
        EtaResponse eta = calculateEta(order, partnerLat, partnerLng);
        publishEtaUpdate(order, eta);
        return eta;
    }

    /**
     * Publishes ETA_CHANGED event to the customer.
     */
    public void publishEtaUpdate(Order order, EtaResponse eta) {
        if (order == null || eta == null) {
            return;
        }

        Long orderId = order.getId();
        EtaUpdateEvent event = new EtaUpdateEvent(
                "delivery-" + orderId,
                eta.getEtaMinutes(),
                eta.getEstimatedArrival(),
                eta.getCalculatedAt()
        );

        // 1. Scoped topic for this specific delivery
        messagingTemplate.convertAndSend("/topic/delivery/" + orderId + "/eta", event);

        // 2. Private customer user queue if customer email is present
        if (order.getCustomer() != null && order.getCustomer().getEmail() != null) {
            messagingTemplate.convertAndSendToUser(
                    order.getCustomer().getEmail(),
                    "/queue/delivery-eta",
                    event
            );
        }

        log.debug("Published ETA_CHANGED for delivery {}: {} minutes, arrival: {}",
                orderId, eta.getEtaMinutes(), eta.getEstimatedArrival());
    }

    /**
     * Caches calculated ETA in Redis.
     */
    public void cacheEta(Long deliveryId, EtaResponse eta) {
        if (deliveryId == null || eta == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(eta);
            Duration ttl = Duration.ofSeconds(cacheTtlSeconds > 0 ? cacheTtlSeconds : 300);
            redisTemplate.opsForValue().set(buildEtaKey(deliveryId), json, ttl);
            log.debug("Cached ETA in Redis for delivery {}: {}", deliveryId, json);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize ETA cache for delivery {}: {}", deliveryId, e.getMessage());
        }
    }

    /**
     * Retrieves cached ETA from Redis.
     */
    public Optional<EtaResponse> getCachedEta(Long deliveryId) {
        if (deliveryId == null) {
            return Optional.empty();
        }
        try {
            String json = redisTemplate.opsForValue().get(buildEtaKey(deliveryId));
            if (json == null || json.isBlank()) {
                return Optional.empty();
            }
            return Optional.of(objectMapper.readValue(json, EtaResponse.class));
        } catch (Exception e) {
            log.error("Failed to read ETA cache for delivery {}: {}", deliveryId, e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Retrieves current ETA for an order, using Redis cache or calculating from database/partner location.
     */
    public Optional<EtaResponse> getLatestEta(Long deliveryId) {
        if (deliveryId == null) {
            return Optional.empty();
        }

        // 1. Check Redis cache first
        Optional<EtaResponse> cached = getCachedEta(deliveryId);
        if (cached.isPresent()) {
            return cached;
        }

        // 2. Fallback: calculate on-demand if order exists
        Optional<Order> orderOpt = orderRepository.findById(deliveryId);
        if (orderOpt.isEmpty()) {
            return Optional.empty();
        }

        Order order = orderOpt.get();
        if (order.getStatus() == OrderStatus.DELIVERED) {
            Instant now = Instant.now();
            return Optional.of(new EtaResponse(deliveryId, 0, now, now, 0.0, 0L, "DELIVERED"));
        }

        DeliveryPartner partner = order.getDeliveryPartner();
        double partnerLat = (partner != null && partner.getLatitude() != null) ? partner.getLatitude() : 12.9716;
        double partnerLng = (partner != null && partner.getLongitude() != null) ? partner.getLongitude() : 77.5946;

        EtaResponse calculated = calculateEta(order, partnerLat, partnerLng);
        return Optional.of(calculated);
    }

    /**
     * Invalidates ETA cache when delivery is completed, cancelled, or reassigned.
     */
    public void invalidateEta(Long deliveryId) {
        if (deliveryId != null) {
            redisTemplate.delete(buildEtaKey(deliveryId));
            log.debug("Invalidated ETA cache for delivery {}", deliveryId);
        }
    }

    public void setCacheTtlSeconds(long cacheTtlSeconds) {
        this.cacheTtlSeconds = cacheTtlSeconds;
    }
}
