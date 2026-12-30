package com.attendance.dto;

import java.time.Instant;
import java.util.List;

public record BiometricStatusResponse(
        boolean faceEnrolled,
        boolean voiceEnrolled,
        List<BiometricRequestRow> requests
) {
    public record BiometricRequestRow(
            Long id,
            Long studentId,
            String studentName,
            String studentEmail,
            String modality,
            Double similarityToExisting,
            String reason,
            String status,
            String adminNote,
            boolean hasOldMedia,
            boolean hasNewMedia,
            Instant requestedAt,
            Instant reviewedAt
    ) {
    }
}
