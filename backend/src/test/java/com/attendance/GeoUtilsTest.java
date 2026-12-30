package com.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.attendance.util.GeoUtils;
import org.junit.jupiter.api.Test;

class GeoUtilsTest {

    @Test
    void returnsZeroForIdenticalCoordinates() {
        double distance = GeoUtils.haversineDistanceMeters(22.5726, 88.3639, 22.5726, 88.3639);
        assertThat(distance).isCloseTo(0.0, within(0.001));
    }

    @Test
    void computesShortClassroomDistanceAccurately() {
        // ~0.00015 deg latitude at equator/mid-latitudes is ~16.7 meters
        double distance = GeoUtils.haversineDistanceMeters(22.57260, 88.36390, 22.57275, 88.36390);
        assertThat(distance).isBetween(15.0, 18.5);
    }

    @Test
    void computesOutsideGeofenceDistanceAccurately() {
        // ~0.001 deg latitude is ~111 meters
        double distance = GeoUtils.haversineDistanceMeters(22.57260, 88.36390, 22.57360, 88.36390);
        assertThat(distance).isBetween(108.0, 114.0);
    }
}
