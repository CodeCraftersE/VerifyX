package com.attendance.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    @Column(name = "face_embedding", columnDefinition = "TEXT")
    private String faceEmbedding;

    @Column(name = "voice_embedding", columnDefinition = "TEXT")
    private String voiceEmbedding;

    @Column(name = "face_media_path", length = 255)
    private String faceMediaPath;

    @Column(name = "voice_media_path", length = 255)
    private String voiceMediaPath;

    @Column(name = "registered_device_id", length = 128, unique = true)
    private String registeredDeviceId;

    public User() {
    }

    public User(String name, String email, String passwordHash, Role role, String faceEmbedding, String voiceEmbedding) {
        this.name = name;
        this.email = email;
        this.passwordHash = passwordHash;
        this.role = role;
        this.faceEmbedding = faceEmbedding;
        this.voiceEmbedding = voiceEmbedding;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public Role getRole() {
        return role;
    }

    public void setRole(Role role) {
        this.role = role;
    }

    public String getFaceEmbedding() {
        return faceEmbedding;
    }

    public void setFaceEmbedding(String faceEmbedding) {
        this.faceEmbedding = faceEmbedding;
    }

    public String getVoiceEmbedding() {
        return voiceEmbedding;
    }

    public void setVoiceEmbedding(String voiceEmbedding) {
        this.voiceEmbedding = voiceEmbedding;
    }

    public String getFaceMediaPath() {
        return faceMediaPath;
    }

    public void setFaceMediaPath(String faceMediaPath) {
        this.faceMediaPath = faceMediaPath;
    }

    public String getVoiceMediaPath() {
        return voiceMediaPath;
    }

    public void setVoiceMediaPath(String voiceMediaPath) {
        this.voiceMediaPath = voiceMediaPath;
    }

    public String getRegisteredDeviceId() {
        return registeredDeviceId;
    }

    public void setRegisteredDeviceId(String registeredDeviceId) {
        this.registeredDeviceId = registeredDeviceId;
    }
}
