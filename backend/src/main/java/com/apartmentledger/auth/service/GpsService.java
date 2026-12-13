package com.apartmentledger.auth.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * GPS service for distance calculation and location matching.
 * Uses Haversine formula for great-circle distance between two GPS points.
 */
@Service
public class GpsService {

    private static final double EARTH_RADIUS_M = 6_371_000.0; // metres

    @Value("${app.gps.green-threshold-m:500}")
    private double greenThresholdM;

    @Value("${app.gps.yellow-threshold-m:1000}")
    private double yellowThresholdM;

    /**
     * Calculate the distance in metres between two GPS points using Haversine formula.
     */
    public double calculateDistanceMetres(BigDecimal lat1, BigDecimal lng1, BigDecimal lat2, BigDecimal lng2) {
        double lat1Rad = Math.toRadians(lat1.doubleValue());
        double lat2Rad = Math.toRadians(lat2.doubleValue());
        double deltaLat = Math.toRadians(lat2.doubleValue() - lat1.doubleValue());
        double deltaLng = Math.toRadians(lng2.doubleValue() - lng1.doubleValue());

        double a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
                + Math.cos(lat1Rad) * Math.cos(lat2Rad)
                * Math.sin(deltaLng / 2) * Math.sin(deltaLng / 2);

        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));

        return EARTH_RADIUS_M * c;
    }

    /**
     * Determine location match status based on distance from society GPS.
     *
     * @return "GREEN" (\u003c 500m), "YELLOW" (500-1000m), or "RED" (\u003e 1000m)
     */
    public String computeLocationMatch(BigDecimal residentLat, BigDecimal residentLng,
                                        BigDecimal societyLat, BigDecimal societyLng) {
        double distance = calculateDistanceMetres(residentLat, residentLng, societyLat, societyLng);

        if (distance <= greenThresholdM) {
            return "GREEN";
        } else if (distance <= yellowThresholdM) {
            return "YELLOW";
        } else {
            return "RED";
        }
    }

    @Value("${app.gps.max-accuracy-m:100}")
    private double maxAccuracyM;

    @Value("${app.gps.society-radius-m:500}")
    private double societyRadiusM;

    /**
     * FT5: the outcome of the registration location check.
     *
     * @param passed     true when the registration can be ACTIVE straight away
     * @param distanceM  metres from the society, when both points are known
     * @param reason     why it failed (MISSING, INACCURATE, OUTSIDE_RADIUS, NO_SOCIETY_LOCATION), or null
     */
    public record LocationCheck(boolean passed, Double distanceM, String reason) {}

    /**
     * A location passes when it is present, its accuracy is known and no worse than
     * app.gps.max-accuracy-m, and (when a society location is given) it is within
     * app.gps.society-radius-m of it. A new society has no reference point, so pass null for
     * societyLat/societyLng to check presence and accuracy only.
     */
    public LocationCheck checkRegistration(BigDecimal lat, BigDecimal lng, Integer accuracyM,
                                           BigDecimal societyLat, BigDecimal societyLng, boolean needsSociety) {
        if (lat == null || lng == null) {
            return new LocationCheck(false, null, "MISSING");
        }
        Double distance = societyLat != null && societyLng != null
                ? calculateDistanceMetres(lat, lng, societyLat, societyLng) : null;
        if (accuracyM == null || accuracyM < 0 || accuracyM > maxAccuracyM) {
            return new LocationCheck(false, distance, "INACCURATE");
        }
        if (needsSociety && distance == null) {
            return new LocationCheck(false, null, "NO_SOCIETY_LOCATION");
        }
        if (distance != null && distance > societyRadiusM) {
            return new LocationCheck(false, distance, "OUTSIDE_RADIUS");
        }
        return new LocationCheck(true, distance, null);
    }
}
