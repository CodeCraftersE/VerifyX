package com.attendance.dto;

import com.attendance.entity.ClassSession;
import java.time.Instant;

public record SessionResponse(
        Long id,
        Long teacherId,
        String subject,
        Double teacherLat,
        Double teacherLng,
        Double radiusMeters,
        int lateAfterMinutes,
        String qrSecretKey,
        boolean active,
        Instant createdAt
) {
    public SessionResponse(
            Long id,
            Long teacherId,
            String subject,
            Double teacherLat,
            Double teacherLng,
            Double radiusMeters,
            String qrSecretKey,
            boolean active,
            Instant createdAt
    ) {
        this(id, teacherId, subject, teacherLat, teacherLng, radiusMeters, 10, qrSecretKey, active, createdAt);
    }

    public static SessionResponse from(ClassSession session) {
        return new SessionResponse(
                session.getId(),
                session.getTeacherId(),
                session.getSubject(),
                session.getTeacherLat(),
                session.getTeacherLng(),
                session.getRadiusMeters(),
                session.effectiveLateAfterMinutes(),
                session.getQrSecretKey(),
                session.isActive(),
                session.getCreatedAt()
        );
    }
}
