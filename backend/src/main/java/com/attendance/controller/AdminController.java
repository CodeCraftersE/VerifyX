package com.attendance.controller;

import com.attendance.dto.AdminDtos.AdminAttendanceRow;
import com.attendance.dto.AdminDtos.AdminCreateUserRequest;
import com.attendance.dto.AdminDtos.AdminOverviewResponse;
import com.attendance.dto.AdminDtos.AdminSessionRow;
import com.attendance.dto.AdminDtos.AdminUpdateAttendanceRequest;
import com.attendance.dto.AdminDtos.AdminUpdateSessionRequest;
import com.attendance.dto.AdminDtos.AdminUpdateUserRequest;
import com.attendance.dto.AdminDtos.AdminUserRow;
import com.attendance.dto.BiometricStatusResponse.BiometricRequestRow;
import com.attendance.dto.FailedAttemptRow;
import com.attendance.service.AdminService;
import com.attendance.service.AdminService.MediaPayload;
import jakarta.validation.Valid;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasRole('ADMIN')")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @GetMapping("/overview")
    public ResponseEntity<AdminOverviewResponse> getOverview() {
        return ResponseEntity.ok(adminService.getOverview());
    }

    // ---- Users ----

    @GetMapping("/users")
    public ResponseEntity<List<AdminUserRow>> listUsers() {
        return ResponseEntity.ok(adminService.listUsers());
    }

    @PostMapping("/users")
    public ResponseEntity<AdminUserRow> createUser(@Valid @RequestBody AdminCreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createUser(request));
    }

    @PutMapping("/users/{id}")
    public ResponseEntity<AdminUserRow> updateUser(
            @PathVariable Long id,
            @Valid @RequestBody AdminUpdateUserRequest request
    ) {
        return ResponseEntity.ok(adminService.updateUser(id, request));
    }

    @PostMapping("/users/{id}/reset-biometrics")
    public ResponseEntity<AdminUserRow> resetBiometrics(
            @PathVariable Long id,
            @RequestParam(defaultValue = "all") String modality
    ) {
        return ResponseEntity.ok(adminService.resetBiometrics(id, modality));
    }

    @PostMapping("/users/{id}/reset-device")
    public ResponseEntity<AdminUserRow> resetDevice(@PathVariable Long id) {
        return ResponseEntity.ok(adminService.resetDevice(id));
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable Long id) {
        adminService.deleteUser(id);
        return ResponseEntity.noContent().build();
    }

    // ---- Sessions ----

    @GetMapping("/sessions")
    public ResponseEntity<List<AdminSessionRow>> listSessions() {
        return ResponseEntity.ok(adminService.listSessions());
    }

    @PutMapping("/sessions/{id}")
    public ResponseEntity<AdminSessionRow> updateSession(
            @PathVariable Long id,
            @Valid @RequestBody AdminUpdateSessionRequest request
    ) {
        return ResponseEntity.ok(adminService.updateSession(id, request));
    }

    @DeleteMapping("/sessions/{id}")
    public ResponseEntity<Void> deleteSession(@PathVariable Long id) {
        adminService.deleteSession(id);
        return ResponseEntity.noContent().build();
    }

    // ---- Attendance ----

    @GetMapping("/attendance")
    public ResponseEntity<List<AdminAttendanceRow>> listAttendance() {
        return ResponseEntity.ok(adminService.listAttendance());
    }

    @PutMapping("/attendance/{id}")
    public ResponseEntity<AdminAttendanceRow> updateAttendance(
            @PathVariable Long id,
            @Valid @RequestBody AdminUpdateAttendanceRequest request
    ) {
        return ResponseEntity.ok(adminService.updateAttendance(id, request));
    }

    @DeleteMapping("/attendance/{id}")
    public ResponseEntity<Void> deleteAttendance(@PathVariable Long id) {
        adminService.deleteAttendance(id);
        return ResponseEntity.noContent().build();
    }

    // ---- Failed Attempts ----

    @GetMapping("/failed-attempts")
    public ResponseEntity<List<FailedAttemptRow>> listFailedAttempts() {
        return ResponseEntity.ok(adminService.listFailedAttempts());
    }

    @DeleteMapping("/failed-attempts/{id}")
    public ResponseEntity<Void> deleteFailedAttempt(@PathVariable Long id) {
        adminService.deleteFailedAttempt(id);
        return ResponseEntity.noContent().build();
    }

    // ---- Biometric Update Requests ----

    @GetMapping("/biometric-requests")
    public ResponseEntity<List<BiometricRequestRow>> listBiometricRequests() {
        return ResponseEntity.ok(adminService.listBiometricRequests());
    }

    @PostMapping("/biometric-requests/{id}/approve")
    public ResponseEntity<BiometricRequestRow> approveBiometricRequest(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body
    ) {
        String note = body == null ? null : body.get("adminNote");
        return ResponseEntity.ok(adminService.approveBiometricRequest(id, note));
    }

    @PostMapping("/biometric-requests/{id}/reject")
    public ResponseEntity<BiometricRequestRow> rejectBiometricRequest(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body
    ) {
        String note = body == null ? null : body.get("adminNote");
        return ResponseEntity.ok(adminService.rejectBiometricRequest(id, note));
    }

    @GetMapping("/users/{id}/media/{modality}")
    public ResponseEntity<byte[]> getUserCurrentMedia(
            @PathVariable Long id,
            @PathVariable String modality
    ) {
        MediaPayload payload = adminService.loadCurrentUserMedia(id, modality);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .body(payload.bytes());
    }

    @GetMapping("/biometric-requests/{id}/media")
    public ResponseEntity<byte[]> getRequestedMedia(@PathVariable Long id) {
        MediaPayload payload = adminService.loadRequestedMedia(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(payload.contentType()))
                .body(payload.bytes());
    }
}
