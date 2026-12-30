package com.attendance.util;

/**
 * Geographic utility methods using the Haversine formula to calculate
 * great-circle distances between two latitude/longitude points on Earth.
 */
public final class GeoUtils {

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private GeoUtils() {
    }

    /**
     * Computes the distance in meters between two GPS coordinates using the Haversine formula.
     *
     * @param lat1 latitude of point 1 in decimal degrees
     * @param lng1 longitude of point 1 in decimal degrees
     * @param lat2 latitude of point 2 in decimal degrees
     * @param lng2 longitude of point 2 in decimal degrees
     * @return distance in meters
     */
    public static double haversineDistanceMeters(double lat1, double lng1, double lat2, double lng2) {
        double lat1Rad = Math.toRadians(lat1);
        double lat2Rad = Math.toRadians(lat2);
        double deltaLat = Math.toRadians(lat2 - lat1);
        double deltaLng = Math.toRadians(lng2 - lng1);

        double sinHalfLat = Math.sin(deltaLat / 2.0);
        double sinHalfLng = Math.sin(deltaLng / 2.0);

        double a = (sinHalfLat * sinHalfLat)
                + Math.cos(lat1Rad) * Math.cos(lat2Rad) * (sinHalfLng * sinHalfLng);

        double clampedA = Math.min(1.0, Math.max(0.0, a));
        double c = 2.0 * Math.atan2(Math.sqrt(clampedA), Math.sqrt(1.0 - clampedA));

        return EARTH_RADIUS_METERS * c;
    }
}
