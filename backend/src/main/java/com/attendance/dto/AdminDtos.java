package com.attendance.dto;

import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;

public final class AdminDtos {

    private AdminDtos() {
    }

    public record AdminUserRow(
            Long id,
            String name,
            String email,
            Role role,
            boolean faceEnrolled,
            boolean voiceEnrolled,
            boolean deviceBound
    ) {
    }

    public record AdminCreateUserRequest(
            @NotBlank(message = "Name is required")
            String name,

            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            String email,

            @NotBlank(message = "Password is required")
            @Size(min = 6, message = "Password must be at least 6 characters")
            String password,

            @NotNull(message = "Role is required")
            Role role
    ) {
    }

    public record AdminUpdateUserRequest(
            @NotBlank(message = "Name is required")
            String name,

            @NotBlank(message = "Email is required")
            @Email(message = "Email must be valid")
            String email,

            @NotNull(message = "Role is required")
            Role role,

            String newPassword
    ) {
    }

    public record AdminSessionRow(
            Long id,
            Long teacherId,
            String teacherName,
            String subject,
            Double teacherLat,
            Double teacherLng,
            Double radiusMeters,
            int lateAfterMinutes,
            boolean active,
            Instant createdAt,
            long attendanceCount,
            long failedCount
    ) {
    }

    public record AdminUpdateSessionRequest(
            @NotBlank(message = "Subject is required")
            String subject,

            @NotNull(message = "teacherLat is required")
            Double teacherLat,

            @NotNull(message = "teacherLng is required")
            Double teacherLng,

            @NotNull(message = "radiusMeters is required")
            Double radiusMeters,

            @NotNull(message = "lateAfterMinutes is required")
            Integer lateAfterMinutes,

            @NotNull(message = "active is required")
            Boolean active
    ) {
    }

    public record AdminAttendanceRow(
            Long id,
            Long sessionId,
            String subject,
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

    public record AdminUpdateAttendanceRequest(
            @NotNull(message = "status is required")
            AttendanceStatus status,
            Double distanceMeters,
            Double faceScore,
            Double voiceScore,
            Boolean manualOverride,
            String overrideReason
    ) {
    }

    public record SubjectReportRow(
            String subject,
            long sessionCount,
            long presentCount,
            long lateCount,
            long totalMarked,
            long failedAttempts,
            double averageAttendanceRate
    ) {
    }

    public record AdminOverviewResponse(
            long totalUsers,
            long totalStudents,
            long totalTeachers,
            long totalAdmins,
            long totalSessions,
            long activeSessions,
            long totalAttendanceRecords,
            long presentCount,
            long lateCount,
            long totalFailedAttempts,
            double overallAttendanceRate,
            List<SubjectReportRow> bySubject
    ) {
    }
}
