package com.attendance.dto;

public record ValidateQrResponse(
        boolean valid,
        Long sessionId,
        double distanceMeters,
        String verificationToken,
        long expiresInSeconds,
        String passphrase,
        String livenessDirection
) {
    public ValidateQrResponse(
            boolean valid,
            Long sessionId,
            double distanceMeters,
            String verificationToken,
            long expiresInSeconds
    ) {
        this(valid, sessionId, distanceMeters, verificationToken, expiresInSeconds, null, "LEFT");
    }

    public ValidateQrResponse(
            boolean valid,
            Long sessionId,
            double distanceMeters,
            String verificationToken,
            long expiresInSeconds,
            String passphrase
    ) {
        this(valid, sessionId, distanceMeters, verificationToken, expiresInSeconds, passphrase, "LEFT");
    }
}
