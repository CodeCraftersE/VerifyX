package com.attendance.dto;

import java.time.Instant;

public record FailedAttemptRow(
        Long attemptId,
        Long sessionId,
        Long studentId,
        String studentName,
        String studentEmail,
        String stage,
        String reason,
        Double distanceMeters,
        Double faceScore,
        Double voiceScore,
        Instant attemptedAt
) {
}
