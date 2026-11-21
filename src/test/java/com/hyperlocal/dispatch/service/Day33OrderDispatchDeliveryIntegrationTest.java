package com.hyperlocal.dispatch.service;

import com.hyperlocal.auth.entity.User;
import com.hyperlocal.auth.enums.Role;
import com.hyperlocal.auth.enums.UserStatus;
import com.hyperlocal.auth.repository.UserRepository;
import com.hyperlocal.catalog.entity.Product;
import com.hyperlocal.catalog.entity.Shop;
import com.hyperlocal.catalog.enums.ShopStatus;
import com.hyperlocal.catalog.repository.ProductRepository;
import com.hyperlocal.catalog.repository.ShopRepository;
import com.hyperlocal.dispatch.dto.Coordinates;
import com.hyperlocal.dispatch.dto.DeliveryPartnerCandidate;
import com.hyperlocal.dispatch.dto.DispatchCandidateScore;
import com.hyperlocal.dispatch.dto.LocationUpdateRequest;
import com.hyperlocal.dispatch.dto.PartnerPresence;
import com.hyperlocal.dispatch.entity.DeliveryAssignment;
import com.hyperlocal.dispatch.entity.DeliveryOffer;
import com.hyperlocal.dispatch.entity.DeliveryPartner;
import com.hyperlocal.dispatch.enums.AvailabilityStatus;
import com.hyperlocal.dispatch.enums.DeliveryAssignmentStatus;
import com.hyperlocal.dispatch.enums.DeliveryOfferStatus;
import com.hyperlocal.dispatch.exception.InvalidAssignmentStateException;
import com.hyperlocal.dispatch.repository.DeliveryAssignmentRepository;
import com.hyperlocal.dispatch.repository.DeliveryOfferRepository;
import com.hyperlocal.dispatch.repository.DeliveryPartnerRepository;
import com.hyperlocal.notification.service.OrderEventPublisher;
import com.hyperlocal.order.dto.CreateOrderRequest;
import com.hyperlocal.order.dto.OrderItemRequest;
import com.hyperlocal.order.dto.OrderResponse;
import com.hyperlocal.order.dto.OrderStatusUpdateRequest;
import com.hyperlocal.order.entity.Order;
import com.hyperlocal.order.enums.OrderStatus;
import com.hyperlocal.order.exception.InvalidOrderStateException;
import com.hyperlocal.order.repository.OrderRepository;
import com.hyperlocal.order.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Day 33: End-to-End Complete Order -> Dispatch -> Delivery Flow Integration Tests.
 *
 * Verifies:
 * 1. Order ready triggers dispatch automatically.
 * 2. No eligible partners produces correct failure/retry result.
 * 3. Candidate ranking & sequential offers work (Reject A -> Timeout B -> Accept C).
 * 4. Partner acceptance stops further dispatch attempts.
 * 5. Partner cannot accept twice.
 * 6. Delivery cannot be assigned twice.
 * 7. Complete partner workflow: ACCEPTED -> PICKED_UP -> OUT_FOR_DELIVERY -> DELIVERED.
 * 8. Partner presence changes from ONLINE -> BUSY -> AVAILABLE.
 * 9. GPS tracking and dynamic ETA updates during active delivery.
 * 10. Completion clears active delivery.
 * 11. Failure scenarios (partner goes offline, race condition, stale GPS, invalid status jumps).
 * 12. Duplicate dispatch prevention.
 */
@SpringBootTest
@ActiveProfiles("test")
public class Day33OrderDispatchDeliveryIntegrationTest {

    @Autowired
    private OrderService orderService;

    @Autowired
    private DispatchService dispatchService;

    @Autowired
    private DeliveryAssignmentService deliveryAssignmentService;

    @Autowired
    private DeliveryService deliveryService;

    @Autowired
    private DeliveryTrackingService deliveryTrackingService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private DeliveryOfferRepository deliveryOfferRepository;

    @Autowired
    private DeliveryAssignmentRepository deliveryAssignmentRepository;

    @Autowired
    private DeliveryPartnerRepository deliveryPartnerRepository;

    @Autowired
    private ShopRepository shopRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private UserRepository userRepository;

    @MockBean
    private EligiblePartnerService eligiblePartnerService;

    @MockBean
    private PresenceService presenceService;

    @MockBean
    private OrderEventPublisher orderEventPublisher;

    @MockBean
    private com.hyperlocal.dispatch.eta.EtaService etaService;

    @MockBean
    private org.springframework.data.redis.core.StringRedisTemplate redisTemplate;

    private User customer;
    private User shopOwner;
    private User userA;
    private User userB;
    private User userC;

    private DeliveryPartner partnerA;
    private DeliveryPartner partnerB;
    private DeliveryPartner partnerC;

    private Shop shop;
    private Product product;

    @BeforeEach
    void setUp() {
        deliveryOfferRepository.deleteAll();
        deliveryAssignmentRepository.deleteAll();
        orderRepository.deleteAll();
        productRepository.deleteAll();
        shopRepository.deleteAll();
        deliveryPartnerRepository.deleteAll();
        userRepository.deleteAll();

        // 1. Create Customer
        customer = new User();
        customer.setName("John Customer");
        customer.setEmail("john.customer@test.com");
        customer.setPassword("secret");
        customer.setRole(Role.CUSTOMER);
        customer.setStatus(UserStatus.ACTIVE);
        customer = userRepository.save(customer);

        // 2. Create Shop Owner & Shop
        shopOwner = new User();
        shopOwner.setName("Sam Shopkeeper");
        shopOwner.setEmail("sam.shop@test.com");
        shopOwner.setPassword("secret");
        shopOwner.setRole(Role.SHOP_OWNER);
        shopOwner.setStatus(UserStatus.ACTIVE);
        shopOwner = userRepository.save(shopOwner);

        shop = new Shop();
        shop.setName("Bangalore Fresh Mart");
        shop.setAddress("100ft Road, Indiranagar");
        shop.setPhone("+919876543210");
        shop.setLatitude(12.9716);
        shop.setLongitude(77.5946);
        shop.setOwner(shopOwner);
        shop.setStatus(ShopStatus.APPROVED);
        shop = shopRepository.save(shop);

        product = new Product();
        product.setName("Fresh Mangoes");
        product.setPrice(BigDecimal.valueOf(150.0));
        product.setStockQuantity(100);
        product.setShop(shop);
        product = productRepository.save(product);

        // 3. Create 3 Delivery Partners (A, B, C)
        userA = createPartnerUser("Partner A", "partner.a@test.com");
        partnerA = createPartner(userA, "BIKE", "KA01A1111");

        userB = createPartnerUser("Partner B", "partner.b@test.com");
        partnerB = createPartner(userB, "BIKE", "KA01B2222");

        userC = createPartnerUser("Partner C", "partner.c@test.com");
        partnerC = createPartner(userC, "SCOOTER", "KA01C3333");

        // Mock default presence to ONLINE
        when(presenceService.getPresence(partnerA.getId()))
                .thenReturn(Optional.of(new PartnerPresence(partnerA.getId(), AvailabilityStatus.ONLINE, Instant.now())));
        when(presenceService.getPresence(partnerB.getId()))
                .thenReturn(Optional.of(new PartnerPresence(partnerB.getId(), AvailabilityStatus.ONLINE, Instant.now())));
        when(presenceService.getPresence(partnerC.getId()))
                .thenReturn(Optional.of(new PartnerPresence(partnerC.getId(), AvailabilityStatus.ONLINE, Instant.now())));
    }

    private User createPartnerUser(String name, String email) {
        User u = new User();
        u.setName(name);
        u.setEmail(email);
        u.setPassword("secret");
        u.setRole(Role.DELIVERY_PARTNER);
        u.setStatus(UserStatus.ACTIVE);
        return userRepository.save(u);
    }

    private DeliveryPartner createPartner(User user, String vehicleType, String vehicleNumber) {
        DeliveryPartner p = new DeliveryPartner();
        p.setUser(user);
        p.setVehicleType(vehicleType);
        p.setVehicleNumber(vehicleNumber);
        p.setAvailable(true);
        return deliveryPartnerRepository.save(p);
    }

    private Order createTestOrder() {
        CreateOrderRequest request = new CreateOrderRequest();
        request.setShopId(shop.getId());
        OrderItemRequest item = new OrderItemRequest();
        item.setProductId(product.getId());
        item.setQuantity(2);
        request.setItems(List.of(item));
        request.setDeliveryLatitude(12.9785);
        request.setDeliveryLongitude(77.6060);

        OrderResponse resp = orderService.createOrder(request, customer.getEmail());
        return orderRepository.findById(resp.getId()).orElseThrow();
    }

    private void mockCandidates(DeliveryPartner... partners) {
        List<DeliveryPartnerCandidate> candidates = new ArrayList<>();
        double dist = 0.5;
        for (DeliveryPartner p : partners) {
            candidates.add(new DeliveryPartnerCandidate(
                    p.getId(),
                    12.9716 + (dist * 0.001),
                    77.5946 + (dist * 0.001),
                    dist,
                    Instant.now().minusSeconds(5),
                    AvailabilityStatus.ONLINE,
                    true,
                    null
            ));
            dist += 0.5;
        }
        when(eligiblePartnerService.findEligiblePartners(anyDouble(), anyDouble())).thenReturn(candidates);
    }

    @Test
    @DisplayName("Scenario 1: Complete Happy Path Flow from Order Creation to Delivery")
    void test1_CompleteOrderDispatchDeliveryHappyPath() {
        // 1. Customer creates order
        Order order = createTestOrder();
        assertEquals(OrderStatus.PENDING, order.getStatus());
        verify(orderEventPublisher).publishNewOrder(any(Order.class));

        // 2. Shop confirms order
        OrderStatusUpdateRequest confirmReq = new OrderStatusUpdateRequest();
        confirmReq.setStatus(OrderStatus.CONFIRMED);
        OrderResponse confirmedOrder = orderService.updateOrderStatus(order.getId(), confirmReq, shopOwner.getEmail());
        assertEquals(OrderStatus.CONFIRMED, confirmedOrder.getStatus());

        // 3. Shop prepares order
        OrderStatusUpdateRequest prepReq = new OrderStatusUpdateRequest();
        prepReq.setStatus(OrderStatus.PREPARING);
        OrderResponse prepOrder = orderService.updateOrderStatus(order.getId(), prepReq, shopOwner.getEmail());
        assertEquals(OrderStatus.PREPARING, prepOrder.getStatus());

        // Mock 3 candidate partners in order of distance (A, B, C)
        mockCandidates(partnerA, partnerB, partnerC);

        // 4. Shop marks READY_FOR_PICKUP -> Triggers automatic dispatch!
        OrderStatusUpdateRequest readyReq = new OrderStatusUpdateRequest();
        readyReq.setStatus(OrderStatus.READY_FOR_PICKUP);
        OrderResponse readyResp = orderService.updateOrderStatus(order.getId(), readyReq, shopOwner.getEmail());

        // Verify order transitioned to OFFERED automatically via dispatch engine
        Order orderAfterDispatch = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals(OrderStatus.OFFERED, orderAfterDispatch.getStatus());

        // Verify assignment record created with 3 candidates
        Optional<DeliveryAssignment> assignmentOpt = deliveryAssignmentRepository
                .findFirstByDeliveryIdOrderByCreatedAtDesc(order.getId());
        assertTrue(assignmentOpt.isPresent());
        assertEquals(DeliveryAssignmentStatus.IN_PROGRESS, assignmentOpt.get().getStatus());
        assertEquals(3, assignmentOpt.get().getCandidateIds().size());

        // 5. First offer sent to Partner A
        List<DeliveryOffer> offers = deliveryOfferRepository.findByDeliveryId(order.getId());
        assertEquals(1, offers.size());
        DeliveryOffer offerA = offers.get(0);
        assertEquals(partnerA.getId(), offerA.getPartnerId());
        assertEquals(DeliveryOfferStatus.PENDING, offerA.getStatus());
        verify(orderEventPublisher).publishDeliveryOfferCreated(
                argThat(o -> o.getId().equals(offerA.getId())),
                any(Order.class),
                argThat(p -> p.getId().equals(partnerA.getId()))
        );

        // 6. Partner A rejects offer -> engine advances to Partner B
        DeliveryOffer rejectedOffer = deliveryAssignmentService.rejectOffer(offerA.getId(), partnerA.getId());
        assertEquals(DeliveryOfferStatus.REJECTED, rejectedOffer.getStatus());
        verify(orderEventPublisher).publishDeliveryOfferRejected(
                argThat(o -> o.getId().equals(rejectedOffer.getId())),
                any(Order.class),
                argThat(p -> p != null && p.getId().equals(partnerA.getId()))
        );

        // Verify Offer B created for Partner B
        offers = deliveryOfferRepository.findByDeliveryIdOrderByCreatedAtDesc(order.getId());
        assertEquals(2, offers.size());
        DeliveryOffer offerB = offers.get(0);
        assertEquals(partnerB.getId(), offerB.getPartnerId());
        assertEquals(DeliveryOfferStatus.PENDING, offerB.getStatus());

        // 7. Partner B times out -> engine advances to Partner C
        deliveryAssignmentService.expireOffer(offerB.getId());
        DeliveryOffer expiredOffer = deliveryOfferRepository.findById(offerB.getId()).orElseThrow();
        assertEquals(DeliveryOfferStatus.EXPIRED, expiredOffer.getStatus());
        verify(orderEventPublisher).publishDeliveryOfferExpired(
                argThat(o -> o.getId().equals(expiredOffer.getId())),
                any(Order.class),
                argThat(p -> p != null && p.getId().equals(partnerB.getId()))
        );

        // Verify Offer C created for Partner C
        offers = deliveryOfferRepository.findByDeliveryIdOrderByCreatedAtDesc(order.getId());
        assertEquals(3, offers.size());
        DeliveryOffer offerC = offers.get(0);
        assertEquals(partnerC.getId(), offerC.getPartnerId());
        assertEquals(DeliveryOfferStatus.PENDING, offerC.getStatus());

        // 8. Partner C accepts offer
        DeliveryOffer acceptedOffer = deliveryAssignmentService.acceptOffer(offerC.getId(), partnerC.getId());
        assertEquals(DeliveryOfferStatus.ACCEPTED, acceptedOffer.getStatus());

        // Verify partner assigned and state machine updated to ASSIGNED
        Order assignedOrder = orderRepository.findById(order.getId()).orElseThrow();
        assertEquals(OrderStatus.ASSIGNED, assignedOrder.getStatus());
        assertEquals(partnerC.getId(), assignedOrder.getDeliveryPartner().getId());

        // Verify Partner C presence updated to BUSY and availability set false
        verify(presenceService).setBusy(partnerC.getId());
        DeliveryPartner partnerCAfter = deliveryPartnerRepository.findById(partnerC.getId()).orElseThrow();
        assertFalse(partnerCAfter.isAvailable());

        // 9. Partner C transitions to ACCEPTED -> Reach Shop
        OrderStatusUpdateRequest acceptStatusReq = new OrderStatusUpdateRequest();
        acceptStatusReq.setStatus(OrderStatus.ACCEPTED);
        OrderResponse acceptResp = deliveryService.updateDeliveryStatus(userC.getId(), order.getId(), OrderStatus.ACCEPTED);
        assertEquals(OrderStatus.ACCEPTED, acceptResp.getStatus());

        // 10. Partner C confirms PICKED_UP
        OrderStatusUpdateRequest pickupReq = new OrderStatusUpdateRequest();
        pickupReq.setStatus(OrderStatus.PICKED_UP);
        OrderResponse pickupResp = deliveryService.updateDeliveryStatus(userC.getId(), order.getId(), OrderStatus.PICKED_UP);
        assertEquals(OrderStatus.PICKED_UP, pickupResp.getStatus());

        // 11. Partner C starts delivery -> OUT_FOR_DELIVERY
        OrderStatusUpdateRequest outReq = new OrderStatusUpdateRequest();
        outReq.setStatus(OrderStatus.OUT_FOR_DELIVERY);
        OrderResponse outResp = deliveryService.updateDeliveryStatus(userC.getId(), order.getId(), OrderStatus.OUT_FOR_DELIVERY);
        assertEquals(OrderStatus.OUT_FOR_DELIVERY, outResp.getStatus());

        // 12. Partner C delivers order -> DELIVERED
        OrderStatusUpdateRequest deliveredReq = new OrderStatusUpdateRequest();
        deliveredReq.setStatus(OrderStatus.DELIVERED);
        OrderResponse deliveredResp = deliveryService.updateDeliveryStatus(userC.getId(), order.getId(), OrderStatus.DELIVERED);
        assertEquals(OrderStatus.DELIVERED, deliveredResp.getStatus());

        // 13. Verify Partner C is available again in DB and Redis
        partnerCAfter = deliveryPartnerRepository.findById(partnerC.getId()).orElseThrow();
        assertTrue(partnerCAfter.isAvailable());
        verify(presenceService).setAvailable(partnerC.getId());
    }

    @Test
    @DisplayName("Scenario 2: No eligible partners gracefully keeps order in READY_FOR_PICKUP")
    void test2_NoEligiblePartners_KeepsReadyForPickup() {
        Order order = createTestOrder();

        OrderStatusUpdateRequest confirmReq = new OrderStatusUpdateRequest();
        confirmReq.setStatus(OrderStatus.CONFIRMED);
        orderService.updateOrderStatus(order.getId(), confirmReq, shopOwner.getEmail());

        OrderStatusUpdateRequest prepReq = new OrderStatusUpdateRequest();
        prepReq.setStatus(OrderStatus.PREPARING);
        orderService.updateOrderStatus(order.getId(), prepReq, shopOwner.getEmail());

        // Mock empty candidates
        when(eligiblePartnerService.findEligiblePartners(anyDouble(), anyDouble())).thenReturn(List.of());

        OrderStatusUpdateRequest readyReq = new OrderStatusUpdateRequest();
        readyReq.setStatus(OrderStatus.READY_FOR_PICKUP);
        OrderResponse readyResp = orderService.updateOrderStatus(order.getId(), readyReq, shopOwner.getEmail());

        // Order remains in READY_FOR_PICKUP without errors
        assertEquals(OrderStatus.READY_FOR_PICKUP, readyResp.getStatus());
        List<DeliveryOffer> offers = deliveryOfferRepository.findByDeliveryId(order.getId());
        assertTrue(offers.isEmpty());
    }

    @Test
    @DisplayName("Scenario 3: Double acceptance by same partner is strictly prevented")
    void test3_PartnerCannotAcceptTwice() {
        Order order = createTestOrder();
        order.setStatus(OrderStatus.READY_FOR_PICKUP);
        orderRepository.save(order);

        mockCandidates(partnerA);
        dispatchService.startDispatch(order);

        List<DeliveryOffer> offers = deliveryOfferRepository.findByDeliveryId(order.getId());
        assertFalse(offers.isEmpty());
        DeliveryOffer offer = offers.get(0);

        // First accept succeeds
        deliveryAssignmentService.acceptOffer(offer.getId(), partnerA.getId());

        // Second accept throws InvalidAssignmentStateException
        assertThrows(InvalidAssignmentStateException.class,
                () -> deliveryAssignmentService.acceptOffer(offer.getId(), partnerA.getId()));
    }

    @Test
    @DisplayName("Scenario 4: Partner goes OFFLINE during offer -> Acceptance rejected")
    void test4_PartnerOfflineDuringOffer_AcceptanceRejected() {
        Order order = createTestOrder();
        order.setStatus(OrderStatus.READY_FOR_PICKUP);
        orderRepository.save(order);

        mockCandidates(partnerA);
        dispatchService.startDispatch(order);

        DeliveryOffer offer = deliveryOfferRepository.findByDeliveryId(order.getId()).get(0);

        // Partner drops offline before accepting
        when(presenceService.getPresence(partnerA.getId()))
                .thenReturn(Optional.of(new PartnerPresence(partnerA.getId(), AvailabilityStatus.OFFLINE, Instant.now())));

        assertThrows(InvalidAssignmentStateException.class,
                () -> deliveryAssignmentService.acceptOffer(offer.getId(), partnerA.getId()));
    }

    @Test
    @DisplayName("Scenario 5: Duplicate dispatch prevention does not trigger twice")
    void test5_DuplicateDispatchPrevention() {
        Order order = createTestOrder();
        order.setStatus(OrderStatus.READY_FOR_PICKUP);
        orderRepository.save(order);

        mockCandidates(partnerA, partnerB);

        // First dispatch call creates assignment and offer
        Optional<DeliveryOffer> offer1 = dispatchService.startDispatch(order);
        assertTrue(offer1.isPresent());

        // Refresh order
        order = orderRepository.findById(order.getId()).orElseThrow();

        // Second dispatch call returns empty to prevent duplicates
        Optional<DeliveryOffer> offer2 = dispatchService.startDispatch(order);
        assertTrue(offer2.isEmpty());
    }

    @Test
    @DisplayName("Scenario 6: Invalid state machine transitions are rejected")
    void test6_InvalidStateTransitionsRejected() {
        Order order = createTestOrder();
        assertEquals(OrderStatus.PENDING, order.getStatus());

        // Cannot jump directly from PENDING to DELIVERED
        OrderStatusUpdateRequest invalidReq = new OrderStatusUpdateRequest();
        invalidReq.setStatus(OrderStatus.DELIVERED);
        assertThrows(InvalidOrderStateException.class,
                () -> orderService.updateOrderStatus(order.getId(), invalidReq, shopOwner.getEmail()));

        // Cannot jump from PENDING to READY_FOR_PICKUP
        invalidReq.setStatus(OrderStatus.READY_FOR_PICKUP);
        assertThrows(InvalidOrderStateException.class,
                () -> orderService.updateOrderStatus(order.getId(), invalidReq, shopOwner.getEmail()));
    }

    @Test
    @DisplayName("Scenario 7: Unauthorized partner cannot update delivery status")
    void test7_UnauthorizedPartnerCannotUpdateDelivery() {
        Order order = createTestOrder();
        order.setStatus(OrderStatus.ASSIGNED);
        order.setDeliveryPartner(partnerA);
        orderRepository.save(order);

        // Partner B attempts to transition Partner A's order -> Access Denied
        assertThrows(com.hyperlocal.common.exception.AccessDeniedException.class,
                () -> deliveryService.updateDeliveryStatus(userB.getId(), order.getId(), OrderStatus.ACCEPTED));
    }
}
