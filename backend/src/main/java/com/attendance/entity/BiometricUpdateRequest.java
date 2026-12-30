package com.attendance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "biometric_update_requests")
public class BiometricUpdateRequest {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(nullable = false, length = 16)
    private String modality; // FACE or VOICE

    @Column(name = "requested_embedding", nullable = false, columnDefinition = "TEXT")
    private String requestedEmbedding;

    @Column(name = "requested_media_path", length = 255)
    private String requestedMediaPath;

    @Column(name = "similarity_to_existing")
    private Double similarityToExisting;

    @Column(length = 255)
    private String reason;

    @Column(nullable = false, length = 16)
    private String status = "PENDING"; // PENDING | APPROVED | REJECTED

    @Column(name = "admin_note", length = 255)
    private String adminNote;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    public BiometricUpdateRequest() {
    }

    public BiometricUpdateRequest(
            Long studentId,
            String modality,
            String requestedEmbedding,
            Double similarityToExisting,
            String reason
    ) {
        this.studentId = studentId;
        this.modality = modality;
        this.requestedEmbedding = requestedEmbedding;
        this.similarityToExisting = similarityToExisting;
        this.reason = reason;
        this.status = "PENDING";
    }

    @PrePersist
    void onCreate() {
        if (this.requestedAt == null) {
            this.requestedAt = Instant.now();
        }
        if (this.status == null) {
            this.status = "PENDING";
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getStudentId() {
        return studentId;
    }

    public void setStudentId(Long studentId) {
        this.studentId = studentId;
    }

    public String getModality() {
        return modality;
    }

    public void setModality(String modality) {
        this.modality = modality;
    }

    public String getRequestedEmbedding() {
        return requestedEmbedding;
    }

    public void setRequestedEmbedding(String requestedEmbedding) {
        this.requestedEmbedding = requestedEmbedding;
    }

    public String getRequestedMediaPath() {
        return requestedMediaPath;
    }

    public void setRequestedMediaPath(String requestedMediaPath) {
        this.requestedMediaPath = requestedMediaPath;
    }

    public Double getSimilarityToExisting() {
        return similarityToExisting;
    }

    public void setSimilarityToExisting(Double similarityToExisting) {
        this.similarityToExisting = similarityToExisting;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getAdminNote() {
        return adminNote;
    }

    public void setAdminNote(String adminNote) {
        this.adminNote = adminNote;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public void setRequestedAt(Instant requestedAt) {
        this.requestedAt = requestedAt;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public void setReviewedAt(Instant reviewedAt) {
        this.reviewedAt = reviewedAt;
    }
}
