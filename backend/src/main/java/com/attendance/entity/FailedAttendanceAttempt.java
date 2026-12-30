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
@Table(name = "failed_attendance_attempts")
public class FailedAttendanceAttempt {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "session_id")
    private Long sessionId;

    @Column(name = "student_id", nullable = false)
    private Long studentId;

    @Column(nullable = false, length = 32)
    private String stage;

    @Column(nullable = false, length = 500)
    private String reason;

    @Column(name = "distance_meters")
    private Double distanceMeters;

    @Column(name = "face_score")
    private Double faceScore;

    @Column(name = "voice_score")
    private Double voiceScore;

    @Column(name = "attempted_at", nullable = false, updatable = false)
    private Instant attemptedAt;

    public FailedAttendanceAttempt() {
    }

    public FailedAttendanceAttempt(
            Long sessionId,
            Long studentId,
            String stage,
            String reason,
            Double distanceMeters,
            Double faceScore,
            Double voiceScore
    ) {
        this.sessionId = sessionId;
        this.studentId = studentId;
        this.stage = stage;
        this.reason = reason;
        this.distanceMeters = distanceMeters;
        this.faceScore = faceScore;
        this.voiceScore = voiceScore;
    }

    @PrePersist
    void onCreate() {
        if (this.attemptedAt == null) {
            this.attemptedAt = Instant.now();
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

    public String getStage() {
        return stage;
    }

    public void setStage(String stage) {
        this.stage = stage;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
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

    public Instant getAttemptedAt() {
        return attemptedAt;
    }

    public void setAttemptedAt(Instant attemptedAt) {
        this.attemptedAt = attemptedAt;
    }
}
