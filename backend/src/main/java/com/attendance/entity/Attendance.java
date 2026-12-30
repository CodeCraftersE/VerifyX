package com.attendance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

@Entity
@Table(
        name = "attendance",
        uniqueConstraints = @UniqueConstraint(columnNames = {"session_id", "student_id"})
)
public class Attendance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id", nullable = false)
    private Long sessionId;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AttendanceStatus status;

    @Column(name = "distance_meters")
    private Double distanceMeters;

    @Column(name = "face_score")
    private Double faceScore;

    @Column(name = "voice_score")
    private Double voiceScore;

    @Column(name = "manual_override")
    private Boolean manualOverride = false;

    @Column(name = "override_reason", length = 255)
    private String overrideReason;

    @Column(name = "passphrase_used", length = 32)
    private String passphraseUsed;

    @Column(name = "marked_at", nullable = false, updatable = false)
    private Instant markedAt;

    public Attendance() {
    }

    public Attendance(
            Long sessionId,
            Long studentId,
            AttendanceStatus status,
            Double distanceMeters,
            Double faceScore,
            Double voiceScore
    ) {
        this.sessionId = sessionId;
        this.studentId = studentId;
        this.status = status;
        this.distanceMeters = distanceMeters;
        this.faceScore = faceScore;
        this.voiceScore = voiceScore;
    }

    @PrePersist
    void onMark() {
        if (this.markedAt == null) {
            this.markedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getSessionId() {
        return sessionId;
    }

    public void setSessionId(Long sessionId) {
        this.sessionId = sessionId;
    }

    public Long getStudentId() {
        return studentId;
    }

    public void setStudentId(Long studentId) {
        this.studentId = studentId;
    }

    public AttendanceStatus getStatus() {
        return status;
    }

    public void setStatus(AttendanceStatus status) {
        this.status = status;
    }

    public Double getDistanceMeters() {
        return distanceMeters;
    }

    public void setDistanceMeters(Double distanceMeters) {
        this.distanceMeters = distanceMeters;
    }

    public Double getFaceScore() {
        return faceScore;
    }

    public void setFaceScore(Double faceScore) {
        this.faceScore = faceScore;
    }

    public Double getVoiceScore() {
        return voiceScore;
    }

    public void setVoiceScore(Double voiceScore) {
        this.voiceScore = voiceScore;
    }

    public boolean isManualOverride() {
        return Boolean.TRUE.equals(manualOverride);
    }

    public void setManualOverride(Boolean manualOverride) {
        this.manualOverride = manualOverride;
    }

    public String getOverrideReason() {
        return overrideReason;
    }

    public void setOverrideReason(String overrideReason) {
        this.overrideReason = overrideReason;
    }

    public String getPassphraseUsed() {
        return passphraseUsed;
    }

    public void setPassphraseUsed(String passphraseUsed) {
        this.passphraseUsed = passphraseUsed;
    }

    public Instant getMarkedAt() {
        return markedAt;
    }

    public void setMarkedAt(Instant markedAt) {
        this.markedAt = markedAt;
    }
}
