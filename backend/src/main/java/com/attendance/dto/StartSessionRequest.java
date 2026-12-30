package com.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public record StartSessionRequest(
        @NotBlank(message = "Subject is required")
        String subject,

        @NotNull(message = "teacherLat is required")
        Double teacherLat,

        @NotNull(message = "teacherLng is required")
        Double teacherLng,

        @Positive(message = "radiusMeters must be positive")
        Double radiusMeters,

        @PositiveOrZero(message = "lateAfterMinutes cannot be negative")
        Integer lateAfterMinutes
) {
    public static final double DEFAULT_RADIUS_METERS = 30.0;
    public static final int DEFAULT_LATE_AFTER_MINUTES = 10;

    public StartSessionRequest(String subject, Double teacherLat, Double teacherLng, Double radiusMeters) {
        this(subject, teacherLat, teacherLng, radiusMeters, DEFAULT_LATE_AFTER_MINUTES);
    }

    public double effectiveRadiusMeters() {
        return radiusMeters == null ? DEFAULT_RADIUS_METERS : radiusMeters;
    }

    public int effectiveLateAfterMinutes() {
        return lateAfterMinutes == null ? DEFAULT_LATE_AFTER_MINUTES : lateAfterMinutes;
    }
}
