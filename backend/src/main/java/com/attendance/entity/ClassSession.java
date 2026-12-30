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
@Table(name = "class_sessions")
public class ClassSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "teacher_id", nullable = false)
    private Long teacherId;

    @Column(nullable = false)
    private String subject;

    @Column(name = "teacher_lat", nullable = false)
    private Double teacherLat;

    @Column(name = "teacher_lng", nullable = false)
    private Double teacherLng;

    @Column(name = "radius_meters", nullable = false)
    private Double radiusMeters;

    @Column(name = "late_after_minutes")
    private Integer lateAfterMinutes = 10;

    @Column(name = "qr_secret_key", nullable = false, length = 128)
    private String qrSecretKey;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public ClassSession() {
    }

    public ClassSession(
            Long teacherId,
            String subject,
            Double teacherLat,
            Double teacherLng,
            Double radiusMeters,
            String qrSecretKey,
            boolean active
    ) {
        this.teacherId = teacherId;
        this.subject = subject;
        this.teacherLat = teacherLat;
        this.teacherLng = teacherLng;
        this.radiusMeters = radiusMeters;
        this.qrSecretKey = qrSecretKey;
        this.active = active;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTeacherId() {
        return teacherId;
    }

    public void setTeacherId(Long teacherId) {
        this.teacherId = teacherId;
    }

    public String getSubject() {
        return subject;
    }

    public void setSubject(String subject) {
        this.subject = subject;
    }

    public Double getTeacherLat() {
        return teacherLat;
    }

    public void setTeacherLat(Double teacherLat) {
        this.teacherLat = teacherLat;
    }

    public Double getTeacherLng() {
        return teacherLng;
    }

    public void setTeacherLng(Double teacherLng) {
        this.teacherLng = teacherLng;
    }

    public Double getRadiusMeters() {
        return radiusMeters;
    }

    public void setRadiusMeters(Double radiusMeters) {
        this.radiusMeters = radiusMeters;
    }

    public Integer getLateAfterMinutes() {
        return lateAfterMinutes;
    }

    public int effectiveLateAfterMinutes() {
        return lateAfterMinutes == null ? 10 : lateAfterMinutes;
    }

    public void setLateAfterMinutes(Integer lateAfterMinutes) {
        this.lateAfterMinutes = lateAfterMinutes;
    }

    public String getQrSecretKey() {
        return qrSecretKey;
    }

    public void setQrSecretKey(String qrSecretKey) {
        this.qrSecretKey = qrSecretKey;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }
}
