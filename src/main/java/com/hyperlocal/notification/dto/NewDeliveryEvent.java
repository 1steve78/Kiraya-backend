package com.hyperlocal.notification.dto;

import java.math.BigDecimal;

public class NewDeliveryEvent {
    private Long deliveryId;
    private Long orderId;
    private Long shopId;
    private String pickupLocation;
    private String dropoffArea;
    private Double estimatedDistanceKm;
    private BigDecimal deliveryFee;

    public NewDeliveryEvent() {
    }

    public NewDeliveryEvent(Long deliveryId, Long orderId, Long shopId, String pickupLocation,
                            String dropoffArea, Double estimatedDistanceKm, BigDecimal deliveryFee) {
        this.deliveryId = deliveryId;
        this.orderId = orderId;
        this.shopId = shopId;
        this.pickupLocation = pickupLocation;
        this.dropoffArea = dropoffArea;
        this.estimatedDistanceKm = estimatedDistanceKm;
        this.deliveryFee = deliveryFee;
    }

    public Long getDeliveryId() {
        return deliveryId;
    }

    public void setDeliveryId(Long deliveryId) {
        this.deliveryId = deliveryId;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Long getShopId() {
        return shopId;
    }

    public void setShopId(Long shopId) {
        this.shopId = shopId;
    }

    public String getPickupLocation() {
        return pickupLocation;
    }

    public void setPickupLocation(String pickupLocation) {
        this.pickupLocation = pickupLocation;
    }

    public String getDropoffArea() {
        return dropoffArea;
    }

    public void setDropoffArea(String dropoffArea) {
        this.dropoffArea = dropoffArea;
    }

    public Double getEstimatedDistanceKm() {
        return estimatedDistanceKm;
    }

    public void setEstimatedDistanceKm(Double estimatedDistanceKm) {
        this.estimatedDistanceKm = estimatedDistanceKm;
    }

    public BigDecimal getDeliveryFee() {
        return deliveryFee;
    }

    public void setDeliveryFee(BigDecimal deliveryFee) {
        this.deliveryFee = deliveryFee;
    }
}
