package com.hyperlocal.dispatch.eta;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hyperlocal.common.model.Location;
import com.hyperlocal.dispatch.util.GeoUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

/**
 * Service to retrieve travel duration and route distance between points.
 * Queries Mapbox Directions API when a valid API token is provided.
 * Gracefully falls back to road-tortuosity Haversine estimation on network errors or missing keys.
 */
@Service
public class DirectionsService {

    private static final Logger log = LoggerFactory.getLogger(DirectionsService.class);

    public record RouteMetrics(
            double distanceMeters,
            long durationSeconds,
            boolean isLiveRoute
    ) {}

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String baseUrl;
    private final double defaultSpeedKmh;

    public DirectionsService(
            ObjectMapper objectMapper,
            RestTemplateBuilder restTemplateBuilder,
            @Value("${mapbox.directions.api-key:${MAPBOX_API_KEY:}}") String apiKey,
            @Value("${mapbox.directions.base-url:https://api.mapbox.com}") String baseUrl,
            @Value("${dispatch.eta.default-speed-kmh:20.0}") double defaultSpeedKmh
    ) {
        this.objectMapper = objectMapper;
        this.restTemplate = restTemplateBuilder
                .setConnectTimeout(Duration.ofSeconds(2))
                .setReadTimeout(Duration.ofSeconds(3))
                .build();
        this.apiKey = apiKey != null ? apiKey.trim() : "";
        this.baseUrl = baseUrl != null ? baseUrl.replaceAll("/+$", "") : "https://api.mapbox.com";
        this.defaultSpeedKmh = defaultSpeedKmh > 0 ? defaultSpeedKmh : 20.0;
    }

    /**
     * Obtains route metrics between origin (partner) and destination (customer).
     */
    public RouteMetrics getRoute(double originLat, double originLng, double destLat, double destLng) {
        if (!apiKey.isEmpty() && !apiKey.equalsIgnoreCase("mock-token") && !apiKey.equalsIgnoreCase("mock-key-for-local")) {
            try {
                // Mapbox Directions API expects {longitude},{latitude};{destinationLongitude},{destinationLatitude}
                String url = String.format("%s/directions/v5/mapbox/driving/%f,%f;%f,%f?access_token=%s&overview=simplified",
                        baseUrl, originLng, originLat, destLng, destLat, apiKey);

                ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    JsonNode root = objectMapper.readTree(response.getBody());
                    JsonNode routes = root.path("routes");
                    if (routes.isArray() && !routes.isEmpty()) {
                        JsonNode primaryRoute = routes.get(0);
                        double distanceMeters = primaryRoute.path("distance").asDouble(0.0);
                        long durationSeconds = Math.round(primaryRoute.path("duration").asDouble(0.0));
                        log.debug("Mapbox Directions API returned distance={}m, duration={}s", distanceMeters, durationSeconds);
                        return new RouteMetrics(distanceMeters, durationSeconds, true);
                    }
                }
            } catch (Exception ex) {
                log.warn("Failed to fetch directions from Mapbox API: {}. Falling back to estimated routing model.", ex.getMessage());
            }
        }

        // Intelligent Fallback: Haversine distance with road winding tortuosity factor (1.35x) and urban speed
        return calculateFallbackRoute(originLat, originLng, destLat, destLng);
    }

    public RouteMetrics calculateFallbackRoute(double originLat, double originLng, double destLat, double destLng) {
        double straightDistanceKm = GeoUtils.calculateHaversineDistanceKm(
                new Location(originLat, originLng),
                new Location(destLat, destLng)
        );

        // Real urban roads are ~35% longer than straight-line distance
        double roadDistanceKm = straightDistanceKm * 1.35;
        double distanceMeters = roadDistanceKm * 1000.0;

        // Duration in seconds = (Distance in km / Speed in km/h) * 3600
        long durationSeconds = Math.round((roadDistanceKm / defaultSpeedKmh) * 3600.0);

        log.debug("Fallback routing: straight={}km, road={}km, speed={}km/h, duration={}s",
                straightDistanceKm, roadDistanceKm, defaultSpeedKmh, durationSeconds);

        return new RouteMetrics(distanceMeters, durationSeconds, false);
    }

    public String getApiKey() {
        return apiKey;
    }

    public String getBaseUrl() {
        return baseUrl;
    }
}
