package com.hyperlocal.dispatch.eta;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.hyperlocal.auth.entity.User;
import com.hyperlocal.catalog.entity.Shop;
import com.hyperlocal.dispatch.entity.DeliveryPartner;
import com.hyperlocal.order.entity.Order;
import com.hyperlocal.order.enums.OrderStatus;
import com.hyperlocal.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EtaServiceTest {

    @Mock
    private DirectionsService directionsService;

    @Mock
    private StringRedisTemplate redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private SimpMessagingTemplate messagingTemplate;

    @Mock
    private OrderRepository orderRepository;

    private EtaCalculator etaCalculator;
    private ObjectMapper objectMapper;
    private EtaService etaService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        etaCalculator = new EtaCalculator();

        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        etaService = new EtaService(
                directionsService,
                etaCalculator,
                redisTemplate,
                objectMapper,
                messagingTemplate,
                orderRepository
        );
    }

    private Order createTestOrder(Long orderId, OrderStatus status) {
        Order order = new Order();
        order.setId(orderId);
        order.setStatus(status);
        order.setDeliveryLatitude(12.9785);
        order.setDeliveryLongitude(77.6060);

        User customer = new User();
        customer.setId(10L);
        customer.setName("John Customer");
        customer.setEmail("customer@example.com");
        order.setCustomer(customer);

        Shop shop = new Shop();
        shop.setId(5L);
        shop.setName("Test Bakery");
        shop.setLatitude(12.9716);
        shop.setLongitude(77.5946);
        order.setShop(shop);

        DeliveryPartner partner = new DeliveryPartner();
        partner.setId(1L);
        partner.setLatitude(12.9720);
        partner.setLongitude(77.5950);
        order.setDeliveryPartner(partner);

        return order;
    }

    @Test
    @DisplayName("Calculate ETA returns correct response, caches in Redis and broadcasts WebSocket event")
    void testCalculateAndPublishEta() {
        Order order = createTestOrder(101L, OrderStatus.OUT_FOR_DELIVERY);

        // 540 seconds = 9 minutes
        when(directionsService.getRoute(anyDouble(), anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(new DirectionsService.RouteMetrics(3200.0, 540L, true));

        EtaResponse response = etaService.calculateAndPublishEta(order, 12.9720, 77.5950);

        assertNotNull(response);
        assertEquals(101L, response.getDeliveryId());
        assertEquals(9, response.getEtaMinutes());
        assertNotNull(response.getEstimatedArrival());
        assertNotNull(response.getCalculatedAt());

        // Verify Redis cache set
        verify(valueOperations, times(1)).set(
                eq("delivery:101:eta"),
                contains("\"etaMinutes\":9"),
                any(Duration.class)
        );

        // Verify WebSocket broadcast to scoped topic
        ArgumentCaptor<EtaUpdateEvent> topicCaptor = ArgumentCaptor.forClass(EtaUpdateEvent.class);
        verify(messagingTemplate, times(1)).convertAndSend(
                eq("/topic/delivery/101/eta"),
                topicCaptor.capture()
        );
        assertEquals("ETA_CHANGED", topicCaptor.getValue().getType());
        assertEquals("delivery-101", topicCaptor.getValue().getDeliveryId());
        assertEquals(9, topicCaptor.getValue().getEtaMinutes());

        // Verify WebSocket broadcast to customer queue
        verify(messagingTemplate, times(1)).convertAndSendToUser(
                eq("customer@example.com"),
                eq("/queue/delivery-eta"),
                any(EtaUpdateEvent.class)
        );
    }

    @Test
    @DisplayName("DELIVERED status produces 0 minutes ETA and caches terminal state")
    void testDeliveredEtaCalculation() {
        Order order = createTestOrder(102L, OrderStatus.DELIVERED);

        EtaResponse response = etaService.calculateEta(order, 12.9785, 77.6060);

        assertNotNull(response);
        assertEquals(0, response.getEtaMinutes());
        verify(directionsService, never()).getRoute(anyDouble(), anyDouble(), anyDouble(), anyDouble());
        verify(valueOperations, times(1)).set(eq("delivery:102:eta"), contains("\"etaMinutes\":0"), any(Duration.class));
    }

    @Test
    @DisplayName("Invalidating ETA deletes Redis cache key")
    void testInvalidateEta() {
        etaService.invalidateEta(103L);
        verify(redisTemplate, times(1)).delete("delivery:103:eta");
    }

    @Test
    @DisplayName("Get latest ETA returns cached value if present in Redis")
    void testGetCachedEta() {
        String cachedJson = "{\"deliveryId\":104,\"etaMinutes\":7,\"estimatedArrival\":\"2026-11-06T07:30:00Z\",\"calculatedAt\":\"2026-11-06T07:23:00Z\"}";
        when(valueOperations.get("delivery:104:eta")).thenReturn(cachedJson);

        Optional<EtaResponse> result = etaService.getLatestEta(104L);

        assertTrue(result.isPresent());
        assertEquals(7, result.get().getEtaMinutes());
        assertEquals(104L, result.get().getDeliveryId());
        verify(orderRepository, never()).findById(anyLong());
    }
}
