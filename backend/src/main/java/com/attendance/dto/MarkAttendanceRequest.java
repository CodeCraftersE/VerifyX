package com.attendance.dto;

import jakarta.validation.constraints.NotNull;

public record MarkAttendanceRequest(
        @NotNull(message = "sessionId is required")
        Long sessionId,

        Double distanceMeters,
        Double faceScore,
        Double voiceScore
) {
}
