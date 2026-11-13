package com.hyperlocal.dispatch.eta;

import com.hyperlocal.dispatch.dto.CustomerLocationBroadcast;
import com.hyperlocal.dispatch.service.DeliveryTrackingService;
import com.hyperlocal.order.entity.Order;
import com.hyperlocal.order.enums.OrderStatus;
import com.hyperlocal.order.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class EtaSchedulerTest {

    @Mock
    private EtaService etaService;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private DeliveryTrackingService deliveryTrackingService;

    private EtaScheduler etaScheduler;

    @BeforeEach
    void setUp() {
        etaScheduler = new EtaScheduler(etaService, orderRepository, deliveryTrackingService);
    }

    @Test
    @DisplayName("Recalculate pulls latest partner location and invokes etaService for each active order")
    void testRecalculateActiveDeliveries() {
        Order activeOrder = new Order();
        activeOrder.setId(201L);
        activeOrder.setStatus(OrderStatus.OUT_FOR_DELIVERY);

        when(orderRepository.findByStatusIn(anyList())).thenReturn(List.of(activeOrder));

        CustomerLocationBroadcast broadcast = new CustomerLocationBroadcast(
                "DELIVERY_LOCATION_UPDATED",
                "delivery-201",
                12.9730,
                77.5960,
                Instant.now()
        );
        when(deliveryTrackingService.getLatestDeliveryLocation(201L)).thenReturn(Optional.of(broadcast));

        etaScheduler.recalculateActiveDeliveriesEta();

        verify(etaService, times(1)).calculateAndPublishEta(eq(activeOrder), eq(12.9730), eq(77.5960));
    }

    @Test
    @DisplayName("No active deliveries skips calculation")
    void testNoActiveDeliveries() {
        when(orderRepository.findByStatusIn(anyList())).thenReturn(List.of());

        etaScheduler.recalculateActiveDeliveriesEta();

        verifyNoInteractions(etaService);
    }
}
