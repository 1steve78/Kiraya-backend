package com.hyperlocal.dispatch.eta;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.web.client.RestTemplateBuilder;

import static org.junit.jupiter.api.Assertions.*;

class DirectionsServiceTest {

    private DirectionsService directionsService;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        // Use blank API key to verify fallback Haversine model
        directionsService = new DirectionsService(
                objectMapper,
                new RestTemplateBuilder(),
                "",
                "https://api.mapbox.com",
                20.0
        );
    }

    @Test
    @DisplayName("Fallback routing computes sensible duration and distance from coordinates")
    void testFallbackRoutingModel() {
        // Indiranagar (12.9716, 77.5946) to Koramangala (12.9785, 77.6060)
        double originLat = 12.9716;
        double originLng = 77.5946;
        double destLat = 12.9785;
        double destLng = 77.6060;

        DirectionsService.RouteMetrics metrics = directionsService.getRoute(originLat, originLng, destLat, destLng);

        assertNotNull(metrics);
        assertFalse(metrics.isLiveRoute());
        assertTrue(metrics.distanceMeters() > 1000);
        assertTrue(metrics.durationSeconds() > 100);
    }

    @Test
    @DisplayName("Identical coordinates yield 0 distance and 0 duration")
    void testZeroDistanceRoute() {
        DirectionsService.RouteMetrics metrics = directionsService.getRoute(12.97, 77.59, 12.97, 77.59);
        assertEquals(0, metrics.durationSeconds());
        assertEquals(0.0, metrics.distanceMeters(), 0.001);
    }
}
