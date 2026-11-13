package com.hyperlocal.notification.dto;

public class OrderAssignedEvent {
    private Long orderId;
    private Long deliveryPartnerId;

    public OrderAssignedEvent() {
    }

    public OrderAssignedEvent(Long orderId, Long deliveryPartnerId) {
        this.orderId = orderId;
        this.deliveryPartnerId = deliveryPartnerId;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Long getDeliveryPartnerId() {
        return deliveryPartnerId;
    }

    public void setDeliveryPartnerId(Long deliveryPartnerId) {
        this.deliveryPartnerId = deliveryPartnerId;
    }
}
