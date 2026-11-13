package com.hyperlocal.dispatch.eta;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public class EtaResponse {

    private Long deliveryId;
    private Integer etaMinutes;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Instant estimatedArrival;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Instant calculatedAt;

    private Double remainingDistanceMeters;
    private Long remainingDurationSeconds;
    private String status;

    public EtaResponse() {
    }

    public EtaResponse(Long deliveryId, Integer etaMinutes, Instant estimatedArrival, Instant calculatedAt) {
        this.deliveryId = deliveryId;
        this.etaMinutes = etaMinutes;
        this.estimatedArrival = estimatedArrival;
        this.calculatedAt = calculatedAt;
    }

    public EtaResponse(Long deliveryId, Integer etaMinutes, Instant estimatedArrival, Instant calculatedAt,
                       Double remainingDistanceMeters, Long remainingDurationSeconds, String status) {
        this.deliveryId = deliveryId;
        this.etaMinutes = etaMinutes;
        this.estimatedArrival = estimatedArrival;
        this.calculatedAt = calculatedAt;
        this.remainingDistanceMeters = remainingDistanceMeters;
        this.remainingDurationSeconds = remainingDurationSeconds;
        this.status = status;
    }

    public Long getDeliveryId() {
        return deliveryId;
    }

    public void setDeliveryId(Long deliveryId) {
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

    public Double getRemainingDistanceMeters() {
        return remainingDistanceMeters;
    }

    public void setRemainingDistanceMeters(Double remainingDistanceMeters) {
        this.remainingDistanceMeters = remainingDistanceMeters;
    }

    public Long getRemainingDurationSeconds() {
        return remainingDurationSeconds;
    }

    public void setRemainingDurationSeconds(Long remainingDurationSeconds) {
        this.remainingDurationSeconds = remainingDurationSeconds;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }
}
