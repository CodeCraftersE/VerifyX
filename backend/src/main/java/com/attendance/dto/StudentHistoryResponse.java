package com.attendance.dto;

import java.util.List;

public record StudentHistoryResponse(
        SubjectSummary overall,
        List<SubjectSummary> bySubject,
        List<HistoryRecord> recentRecords
) {
    public record SubjectSummary(
            String subject,
            long totalClasses,
            long attendedClasses,
            long lateClasses,
            long missedClasses,
            double percentage,
            boolean belowThreshold,
            long classesNeededFor75
    ) {
    }

    public record HistoryRecord(
            Long sessionId,
            String subject,
            String sessionDate,
            String status,
            Double distanceMeters,
            Double faceScore,
            Double voiceScore,
            boolean manualOverride,
            String overrideReason
    ) {
    }
}
