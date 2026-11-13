package com.hyperlocal.dispatch.eta;

import com.hyperlocal.dispatch.dto.CustomerLocationBroadcast;
import com.hyperlocal.dispatch.entity.DeliveryPartner;
import com.hyperlocal.dispatch.service.DeliveryTrackingService;
import com.hyperlocal.order.entity.Order;
import com.hyperlocal.order.enums.OrderStatus;
import com.hyperlocal.order.repository.OrderRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Periodically triggers ETA recalculation for active deliveries.
 * Configured via dispatch.eta-update-interval-seconds (defaults to 30s).
 */
@Component
public class EtaScheduler {

    private static final Logger log = LoggerFactory.getLogger(EtaScheduler.class);

    private final EtaService etaService;
    private final OrderRepository orderRepository;
    private final DeliveryTrackingService deliveryTrackingService;

    public EtaScheduler(
            EtaService etaService,
            OrderRepository orderRepository,
            DeliveryTrackingService deliveryTrackingService
    ) {
        this.etaService = etaService;
        this.orderRepository = orderRepository;
        this.deliveryTrackingService = deliveryTrackingService;
    }

    /**
     * Periodic task to recalculate ETA for all currently active deliveries.
     */
    @Transactional(readOnly = true)
    @Scheduled(fixedRateString = "${dispatch.eta-update-interval-seconds:30}000", initialDelay = 10000)
    public void recalculateActiveDeliveriesEta() {
        List<OrderStatus> activeStatuses = DeliveryTrackingService.ACTIVE_DELIVERY_STATUSES;
        List<Order> activeOrders;

        try {
            activeOrders = orderRepository.findByStatusIn(activeStatuses);
        } catch (Exception e) {
            log.error("Failed to fetch active deliveries for ETA recalculation: {}", e.getMessage());
            return;
        }

        if (activeOrders.isEmpty()) {
            log.trace("No active deliveries to recalculate ETA for.");
            return;
        }

        log.debug("Recalculating ETA for {} active deliveries...", activeOrders.size());

        for (Order order : activeOrders) {
            try {
                recalculateForOrder(order);
            } catch (Exception ex) {
                log.warn("Error during scheduled ETA recalculation for order {}: {}", order.getId(), ex.getMessage());
            }
        }
    }

    @Transactional(readOnly = true)
    public void recalculateForOrder(Order order) {
        if (order == null || order.getId() == null) {
            return;
        }

        Long orderId = order.getId();

        // 1. Get latest GPS location from Redis
        Optional<CustomerLocationBroadcast> latestLocationOpt = deliveryTrackingService.getLatestDeliveryLocation(orderId);

        double partnerLat;
        double partnerLng;

        if (latestLocationOpt.isPresent()) {
            partnerLat = latestLocationOpt.get().lat();
            partnerLng = latestLocationOpt.get().lng();
        } else {
            // Fallback to partner entity last-known coordinates
            try {
                DeliveryPartner partner = order.getDeliveryPartner();
                if (partner != null && partner.getLatitude() != null && partner.getLongitude() != null) {
                    partnerLat = partner.getLatitude();
                    partnerLng = partner.getLongitude();
                } else {
                    partnerLat = (order.getShop() != null && order.getShop().getLatitude() != null)
                            ? order.getShop().getLatitude() : 12.9716;
                    partnerLng = (order.getShop() != null && order.getShop().getLongitude() != null)
                            ? order.getShop().getLongitude() : 77.5946;
                }
            } catch (Exception e) {
                partnerLat = 12.9716;
                partnerLng = 77.5946;
            }
        }

        // 2. Calculate remaining duration and broadcast ETA update
        etaService.calculateAndPublishEta(order, partnerLat, partnerLng);
    }
}
