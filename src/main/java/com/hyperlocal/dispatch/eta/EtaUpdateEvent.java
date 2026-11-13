package com.hyperlocal.dispatch.eta;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

/**
 * WebSocket event payload broadcast to authorized tracking clients.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class EtaUpdateEvent {

    private String type = "ETA_CHANGED";
    private String deliveryId;
    private Integer etaMinutes;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Instant estimatedArrival;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Instant calculatedAt;

    public EtaUpdateEvent() {
    }

    public EtaUpdateEvent(String deliveryId, Integer etaMinutes, Instant estimatedArrival, Instant calculatedAt) {
        this.type = "ETA_CHANGED";
        this.deliveryId = deliveryId;
        this.etaMinutes = etaMinutes;
        this.estimatedArrival = estimatedArrival;
        this.calculatedAt = calculatedAt;
    }

    public String getType() {
        return type;
    }

    public void setType(String type) {
        this.type = type;
    }

    public String getDeliveryId() {
        return deliveryId;
    }

    public void setDeliveryId(String deliveryId) {
        this.deliveryId = deliveryId;
    }

    public Integer getEtaMinutes() {
        return etaMinutes;
    }

    public void setEtaMinutes(Integer etaMinutes) {
        this.etaMinutes = etaMinutes;
    }

    public Instant getEstimatedArrival() {
        return estimatedArrival;
    }

    public void setEstimatedArrival(Instant estimatedArrival) {
        this.estimatedArrival = estimatedArrival;
    }

    public Instant getCalculatedAt() {
        return calculatedAt;
    }

    public void setCalculatedAt(Instant calculatedAt) {
        this.calculatedAt = calculatedAt;
    }
}
