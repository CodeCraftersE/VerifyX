package com.attendance.dto;

public record QrTokenResponse(
        Long sessionId,
        String qrToken,
        long issuedAtEpochMs,
        long expiresInSeconds
) {
}
