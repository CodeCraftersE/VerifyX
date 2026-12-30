package com.attendance.dto;

import com.attendance.entity.Attendance;
import com.attendance.entity.AttendanceStatus;
import java.time.Instant;

public record AttendanceResponse(
        Long id,
        Long sessionId,
        Long studentId,
        AttendanceStatus status,
        Double distanceMeters,
        Double faceScore,
        Double voiceScore,
        Instant markedAt
) {
    public static AttendanceResponse from(Attendance attendance) {
        return new AttendanceResponse(
                attendance.getId(),
                attendance.getSessionId(),
                attendance.getStudentId(),
                attendance.getStatus(),
                attendance.getDistanceMeters(),
                attendance.getFaceScore(),
                attendance.getVoiceScore(),
                attendance.getMarkedAt()
        );
    }
}
