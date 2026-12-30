package com.attendance.dto;

import com.attendance.entity.AttendanceStatus;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ManualMarkRequest(
        @NotBlank(message = "studentEmail is required")
        @Email(message = "studentEmail must be valid")
        String studentEmail,

        AttendanceStatus status,

        @NotBlank(message = "reason is required")
        String reason
) {
    public AttendanceStatus effectiveStatus() {
        return status == null ? AttendanceStatus.PRESENT : status;
    }
}
