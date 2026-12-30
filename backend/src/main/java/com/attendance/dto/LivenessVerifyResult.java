package com.attendance.dto;

import java.util.List;

public record LivenessVerifyResult(
        boolean match,
        double score,
        double threshold,
        boolean livenessPassed,
        boolean spoofDetected,
        double spoofScore,
        List<String> spoofReasons,
        double yawDelta,
        double frame1Score,
        double frame2Score,
        String detail
) {
}
