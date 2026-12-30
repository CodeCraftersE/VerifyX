package com.attendance.dto;

public record BiometricVerifyResult(
        boolean match,
        double score,
        double threshold
) {
}
