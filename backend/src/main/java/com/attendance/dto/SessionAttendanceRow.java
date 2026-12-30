package com.attendance.dto;

import com.attendance.entity.AttendanceStatus;
import java.time.Instant;

public record SessionAttendanceRow(
        Long attendanceId,
        Long studentId,
        String studentName,
        String studentEmail,
        AttendanceStatus status,
        Double distanceMeters,
        Double faceScore,
        Double voiceScore,
        boolean manualOverride,
        String overrideReason,
        Instant markedAt
) {
}
