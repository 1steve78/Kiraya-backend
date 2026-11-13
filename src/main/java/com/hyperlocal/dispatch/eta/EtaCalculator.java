package com.hyperlocal.dispatch.eta;

import com.hyperlocal.order.enums.OrderStatus;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Calculates human-facing arrival time and remaining minutes from route duration.
 */
@Component
public class EtaCalculator {

    /**
     * Calculates ETA in minutes and projected arrival timestamp.
     *
     * @param durationSeconds travel duration along the route in seconds
     * @param status current delivery status
     * @param now current reference timestamp
     * @return CalculatedEta record
     */
    public CalculatedEta calculate(long durationSeconds, OrderStatus status, Instant now) {
        if (now == null) {
            now = Instant.now();
        }

        if (status == OrderStatus.DELIVERED) {
            return new CalculatedEta(0, now, now);
        }

        if (durationSeconds <= 0) {
            return new CalculatedEta(0, now, now);
        }

        // Convert seconds to minutes (minimum 1 minute while active on route)
        int etaMinutes = (int) Math.max(1, Math.round(durationSeconds / 60.0));
        Instant estimatedArrival = now.plusSeconds(durationSeconds);

        return new CalculatedEta(etaMinutes, estimatedArrival, now);
    }

    public CalculatedEta calculate(long durationSeconds, OrderStatus status) {
        return calculate(durationSeconds, status, Instant.now());
    }

    public record CalculatedEta(
            int etaMinutes,
            Instant estimatedArrival,
            Instant calculatedAt
    ) {}
}
