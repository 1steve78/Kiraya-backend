package com.hyperlocal.dispatch.eta;

import com.hyperlocal.order.enums.OrderStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class EtaCalculatorTest {

    private EtaCalculator etaCalculator;

    @BeforeEach
    void setUp() {
        etaCalculator = new EtaCalculator();
    }

    @Test
    @DisplayName("540 seconds converts to 9 minutes ETA")
    void testStandardDurationConversion() {
        Instant now = Instant.parse("2026-11-06T07:21:00Z");
        EtaCalculator.CalculatedEta eta = etaCalculator.calculate(540, OrderStatus.OUT_FOR_DELIVERY, now);

        assertEquals(9, eta.etaMinutes());
        assertEquals(Instant.parse("2026-11-06T07:30:00Z"), eta.estimatedArrival());
        assertEquals(now, eta.calculatedAt());
    }

    @Test
    @DisplayName("Short non-zero duration rounds to at least 1 minute")
    void testShortDurationCeilMinimum() {
        Instant now = Instant.now();
        EtaCalculator.CalculatedEta eta = etaCalculator.calculate(25, OrderStatus.OUT_FOR_DELIVERY, now);

        assertEquals(1, eta.etaMinutes());
        assertTrue(eta.estimatedArrival().isAfter(now));
    }

    @Test
    @DisplayName("Zero or negative duration yields 0 minutes")
    void testZeroDuration() {
        Instant now = Instant.now();
        EtaCalculator.CalculatedEta eta = etaCalculator.calculate(0, OrderStatus.OUT_FOR_DELIVERY, now);

        assertEquals(0, eta.etaMinutes());
        assertEquals(now, eta.estimatedArrival());
    }

    @Test
    @DisplayName("DELIVERED status always yields 0 minutes ETA")
    void testDeliveredStatus() {
        Instant now = Instant.now();
        EtaCalculator.CalculatedEta eta = etaCalculator.calculate(1200, OrderStatus.DELIVERED, now);

        assertEquals(0, eta.etaMinutes());
        assertEquals(now, eta.estimatedArrival());
    }
}
