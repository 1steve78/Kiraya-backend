package com.hyperlocal.notification.dto;

import com.hyperlocal.order.enums.OrderStatus;

public class OrderStatusEvent {
    private Long orderId;
    private OrderStatus status;

    public OrderStatusEvent() {
    }

    public OrderStatusEvent(Long orderId, OrderStatus status) {
        this.orderId = orderId;
        this.status = status;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public OrderStatus getStatus() {
        return status;
    }

    public void setStatus(OrderStatus status) {
        this.status = status;
    }
}
