package com.attendance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record ValidateQrRequest(
        @NotBlank(message = "qrToken is required")
        String qrToken,

        @NotNull(message = "studentLat is required")
        Double studentLat,

        @NotNull(message = "studentLng is required")
        Double studentLng
) {
}
