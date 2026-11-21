package com.hyperlocal.dispatch.service;

import com.hyperlocal.common.exception.AccessDeniedException;
import com.hyperlocal.dispatch.dto.AssignDeliveryRequest;
import com.hyperlocal.dispatch.dto.AvailabilityRequest;
import com.hyperlocal.dispatch.entity.DeliveryOffer;
import com.hyperlocal.dispatch.entity.DeliveryPartner;
import com.hyperlocal.dispatch.enums.DeliveryOfferStatus;
import com.hyperlocal.dispatch.exception.DeliveryPartnerNotFoundException;
import com.hyperlocal.dispatch.repository.DeliveryOfferRepository;
import com.hyperlocal.dispatch.repository.DeliveryPartnerRepository;
import com.hyperlocal.notification.service.OrderEventPublisher;
import com.hyperlocal.order.dto.OrderItemResponse;
import com.hyperlocal.order.dto.OrderResponse;
import com.hyperlocal.order.entity.Order;
import com.hyperlocal.order.enums.OrderStatus;
import com.hyperlocal.order.exception.InvalidOrderStateException;
import com.hyperlocal.order.exception.OrderNotFoundException;
import com.hyperlocal.order.repository.OrderRepository;
import com.hyperlocal.order.service.OrderStateMachine;
import com.hyperlocal.dispatch.eta.EtaService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;

import jakarta.transaction.Transactional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class DeliveryService {

    private final DeliveryPartnerRepository deliveryPartnerRepository;
    private final OrderRepository orderRepository;
    private final OrderStateMachine orderStateMachine;
    private final OrderEventPublisher orderEventPublisher;
    private final EtaService etaService;
    private final PresenceService presenceService;
    private final DeliveryAssignmentService deliveryAssignmentService;
    private final DeliveryOfferRepository deliveryOfferRepository;

    @Autowired
    public DeliveryService(DeliveryPartnerRepository deliveryPartnerRepository,
                           OrderRepository orderRepository,
                           OrderStateMachine orderStateMachine,
                           OrderEventPublisher orderEventPublisher,
                           @Autowired(required = false) EtaService etaService,
                           @Autowired(required = false) PresenceService presenceService,
                           @Autowired(required = false) @Lazy DeliveryAssignmentService deliveryAssignmentService,
                           @Autowired(required = false) DeliveryOfferRepository deliveryOfferRepository) {
        this.deliveryPartnerRepository = deliveryPartnerRepository;
        this.orderRepository = orderRepository;
        this.orderStateMachine = orderStateMachine;
        this.orderEventPublisher = orderEventPublisher;
        this.etaService = etaService;
        this.presenceService = presenceService;
        this.deliveryAssignmentService = deliveryAssignmentService;
        this.deliveryOfferRepository = deliveryOfferRepository;
    }

    public DeliveryService(DeliveryPartnerRepository deliveryPartnerRepository,
                           OrderRepository orderRepository,
                           OrderStateMachine orderStateMachine,
                           OrderEventPublisher orderEventPublisher,
                           EtaService etaService) {
        this(deliveryPartnerRepository, orderRepository, orderStateMachine, orderEventPublisher, etaService, null, null, null);
    }

    public DeliveryService(DeliveryPartnerRepository deliveryPartnerRepository,
                           OrderRepository orderRepository,
                           OrderStateMachine orderStateMachine,
                           OrderEventPublisher orderEventPublisher) {
        this(deliveryPartnerRepository, orderRepository, orderStateMachine, orderEventPublisher, null, null, null, null);
    }

    @Transactional
    public void updateAvailability(Long userId, AvailabilityRequest request) {
        DeliveryPartner partner = deliveryPartnerRepository.findByUserId(userId)
                .orElseThrow(() -> new DeliveryPartnerNotFoundException("Delivery profile not found for user id: " + userId));
        partner.setAvailable(request.isAvailable());
        deliveryPartnerRepository.save(partner);
    }

    @Transactional
    public OrderResponse assignDelivery(Long orderId, AssignDeliveryRequest request) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found with id: " + orderId));

        if (order.getStatus() != OrderStatus.READY_FOR_PICKUP) {
            throw new InvalidOrderStateException("Order must be READY_FOR_PICKUP to assign delivery");
        }

        if (order.getDeliveryPartner() != null) {
            throw new InvalidOrderStateException("Order is already assigned to a delivery partner");
        }

        DeliveryPartner partner = deliveryPartnerRepository.findById(request.getDeliveryPartnerId())
                .orElseThrow(() -> new DeliveryPartnerNotFoundException("Delivery Partner not found with id: " + request.getDeliveryPartnerId()));

        if (!partner.isAvailable()) {
            throw new InvalidOrderStateException("Delivery Partner is currently unavailable");
        }

        order.setDeliveryPartner(partner);
        order.setStatus(OrderStatus.ASSIGNED);
        partner.setAvailable(false);
        deliveryPartnerRepository.save(partner);

        Order savedOrder = orderRepository.save(order);
        return mapToResponse(savedOrder);
    }

    public Page<OrderResponse> getMyAssignedOrders(Long userId, OrderStatus status, Pageable pageable) {
        DeliveryPartner partner = deliveryPartnerRepository.findByUserId(userId)
                .orElseThrow(() -> new DeliveryPartnerNotFoundException("Delivery profile not found for user id: " + userId));

        Page<Order> ordersPage;
        if (status != null) {
            ordersPage = orderRepository.findByDeliveryPartnerIdAndStatus(partner.getId(), status, pageable);
        } else {
            ordersPage = orderRepository.findByDeliveryPartnerId(partner.getId(), pageable);
        }

        return ordersPage.map(this::mapToResponse);
    }

    @Transactional
    public OrderResponse updateDeliveryStatus(Long userId, Long orderId, OrderStatus newStatus) {
        DeliveryPartner partner = deliveryPartnerRepository.findByUserId(userId)
                .orElseThrow(() -> new DeliveryPartnerNotFoundException("Delivery profile not found for user id: " + userId));

        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Order not found with id: " + orderId));

        // If order is unassigned (or OFFERED/READY_FOR_PICKUP), and partner is trying to ACCEPT it
        if ((order.getDeliveryPartner() == null || order.getStatus() == OrderStatus.OFFERED) && newStatus == OrderStatus.ACCEPTED) {
            if (order.getStatus() != OrderStatus.READY_FOR_PICKUP && order.getStatus() != OrderStatus.OFFERED) {
                throw new InvalidOrderStateException("Order must be READY_FOR_PICKUP or OFFERED to accept");
            }

            // Check if active DeliveryOffer exists for this partner
            if (deliveryOfferRepository != null && deliveryAssignmentService != null) {
                Optional<DeliveryOffer> pendingOffer = deliveryOfferRepository
                        .findFirstByPartnerIdAndStatus(partner.getId(), DeliveryOfferStatus.PENDING)
                        .filter(o -> o.getDeliveryId().equals(orderId));

                if (pendingOffer.isPresent()) {
                    deliveryAssignmentService.acceptOffer(pendingOffer.get().getId(), partner.getId());
                    Order updatedOrder = orderRepository.findById(orderId).orElse(order);
                    updatedOrder.setStatus(OrderStatus.ACCEPTED);
                    Order savedOrder = orderRepository.save(updatedOrder);
                    if (orderEventPublisher != null) {
                        orderEventPublisher.publishOrderStatusChanged(savedOrder);
                        orderEventPublisher.publishDeliveryStatusChanged(savedOrder);
                    }
                    return mapToResponse(savedOrder);
                }
            }

            // Direct assignment
            order.setDeliveryPartner(partner);
            order.setStatus(OrderStatus.ACCEPTED);
            partner.setAvailable(false);
            deliveryPartnerRepository.save(partner);
            if (presenceService != null) {
                presenceService.setBusy(partner.getId());
            }
            
            Order savedOrder = orderRepository.save(order);
            if (orderEventPublisher != null) {
                orderEventPublisher.publishOrderAssigned(savedOrder);
                orderEventPublisher.publishOrderStatusChanged(savedOrder);
                orderEventPublisher.publishDeliveryStatusChanged(savedOrder);
            }
            return mapToResponse(savedOrder);
        }

        // Strict Resource Ownership Check for already assigned orders
        if (order.getDeliveryPartner() == null || !order.getDeliveryPartner().getId().equals(partner.getId())) {
            throw new AccessDeniedException("You are not assigned to this order.");
        }

        if (!orderStateMachine.canTransition(order.getStatus(), newStatus)) {
            throw new InvalidOrderStateException("Order cannot transition from "
                    + order.getStatus() + " to " + newStatus);
        }

        order.setStatus(newStatus);

        if (newStatus == OrderStatus.DELIVERED) {
            partner.setAvailable(true);
            deliveryPartnerRepository.save(partner);
            if (presenceService != null) {
                presenceService.setAvailable(partner.getId());
            }
            if (etaService != null) {
                etaService.calculateAndPublishEta(order, order.getDeliveryLatitude(), order.getDeliveryLongitude());
                etaService.invalidateEta(order.getId());
            }
        }

        Order savedOrder = orderRepository.save(order);
        if (orderEventPublisher != null) {
            orderEventPublisher.publishOrderStatusChanged(savedOrder);
            orderEventPublisher.publishDeliveryStatusChanged(savedOrder);
        }
        return mapToResponse(savedOrder);
    }

    private OrderResponse mapToResponse(Order order) {
        OrderResponse response = new OrderResponse();
        response.setId(order.getId());
        if (order.getShop() != null) {
            response.setShopId(order.getShop().getId());
            response.setShopName(order.getShop().getName());
        }
        if (order.getCustomer() != null) {
            response.setCustomerId(order.getCustomer().getId());
            response.setCustomerName(order.getCustomer().getName());
        }
        response.setStatus(order.getStatus());
        response.setTotalAmount(order.getTotalAmount());
        response.setDeliveryLatitude(order.getDeliveryLatitude());
        response.setDeliveryLongitude(order.getDeliveryLongitude());
        if (order.getDeliveryPartner() != null) {
            response.setDeliveryPartnerId(order.getDeliveryPartner().getId());
            if (order.getDeliveryPartner().getUser() != null) {
                response.setDeliveryPartnerName(order.getDeliveryPartner().getUser().getName());
            }
        }
        response.setCreatedAt(order.getCreatedAt());
        response.setUpdatedAt(order.getUpdatedAt());

        if (order.getItems() != null) {
            response.setItems(order.getItems().stream().map(item -> {
                OrderItemResponse itemResponse = new OrderItemResponse();
                itemResponse.setId(item.getId());
                if (item.getProduct() != null) {
                    itemResponse.setProductId(item.getProduct().getId());
                    itemResponse.setProductName(item.getProduct().getName());
                }
                itemResponse.setQuantity(item.getQuantity());
                itemResponse.setUnitPrice(item.getUnitPrice());
                itemResponse.setSubtotal(item.getSubtotal());
                return itemResponse;
            }).toList());
        }

        return response;
    }
}
