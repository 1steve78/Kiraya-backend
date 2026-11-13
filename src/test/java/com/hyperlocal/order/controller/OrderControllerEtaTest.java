package com.hyperlocal.order.controller;

import com.hyperlocal.auth.entity.User;
import com.hyperlocal.dispatch.eta.EtaResponse;
import com.hyperlocal.dispatch.eta.EtaService;
import com.hyperlocal.dispatch.service.DeliveryTrackingService;
import com.hyperlocal.dispatch.service.DispatchService;
import com.hyperlocal.order.dto.OrderResponse;
import com.hyperlocal.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderControllerEtaTest {

    @Mock
    private OrderService orderService;

    @Mock
    private DispatchService dispatchService;

    @Mock
    private DeliveryTrackingService deliveryTrackingService;

    @Mock
    private EtaService etaService;

    private OrderController orderController;
    private User testUser;

    @BeforeEach
    void setUp() {
        orderController = new OrderController(orderService, dispatchService, deliveryTrackingService, etaService);
        testUser = new User();
        testUser.setId(10L);
        testUser.setEmail("customer@example.com");
    }

    @Test
    @DisplayName("GET /orders/{orderId}/eta returns ETA when available")
    void testGetOrderEtaSuccess() {
        Long orderId = 123L;
        when(orderService.getOrderById(orderId, "customer@example.com")).thenReturn(new OrderResponse());

        EtaResponse mockEta = new EtaResponse(orderId, 9, Instant.now().plusSeconds(540), Instant.now());
        when(etaService.getLatestEta(orderId)).thenReturn(Optional.of(mockEta));

        ResponseEntity<EtaResponse> response = orderController.getOrderEta(orderId, testUser);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertEquals(9, response.getBody().getEtaMinutes());
        assertEquals(orderId, response.getBody().getDeliveryId());
    }

    @Test
    @DisplayName("GET /orders/{orderId}/eta returns 204 No Content when no ETA available")
    void testGetOrderEtaNoContent() {
        Long orderId = 124L;
        when(orderService.getOrderById(orderId, "customer@example.com")).thenReturn(new OrderResponse());
        when(etaService.getLatestEta(orderId)).thenReturn(Optional.empty());

        ResponseEntity<EtaResponse> response = orderController.getOrderEta(orderId, testUser);

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        assertNull(response.getBody());
    }
}
