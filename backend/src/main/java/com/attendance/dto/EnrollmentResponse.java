package com.attendance.dto;

public record EnrollmentResponse(
        boolean enrolled,
        String modality,
        int embeddingDimensions,
        boolean pendingApproval,
        String status,
        String message
) {
    public EnrollmentResponse(boolean enrolled, String modality, int embeddingDimensions) {
        this(enrolled, modality, embeddingDimensions, false, "ENROLLED", "Enrolled successfully");
    }
}
