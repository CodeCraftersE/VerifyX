package com.attendance.controller;

import com.attendance.dto.FailedAttemptRow;
import com.attendance.dto.ManualMarkRequest;
import com.attendance.dto.QrTokenResponse;
import com.attendance.dto.SessionAttendanceRow;
import com.attendance.dto.SessionResponse;
import com.attendance.dto.StartSessionRequest;
import com.attendance.service.SessionService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sessions")
public class SessionController {

    private final SessionService sessionService;

    public SessionController(SessionService sessionService) {
        this.sessionService = sessionService;
    }

    @PostMapping("/start")
    @PreAuthorize("hasRole('TEACHER')")
    public ResponseEntity<SessionResponse> startSession(
            Authentication authentication,
            @Valid @RequestBody StartSessionRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(sessionService.startSession(authentication.getName(), request));
    }

    @PostMapping("/{sessionId}/end")
    @PreAuthorize("hasRole('TEACHER')")
    public ResponseEntity<SessionResponse> endSession(
            Authentication authentication,
            @PathVariable Long sessionId
    ) {
        return ResponseEntity.ok(sessionService.endSession(authentication.getName(), sessionId));
    }

    @GetMapping("/{sessionId}/qr-token")
    @PreAuthorize("hasRole('TEACHER')")
    public ResponseEntity<QrTokenResponse> getQrToken(
            Authentication authentication,
            @PathVariable Long sessionId
    ) {
        return ResponseEntity.ok(sessionService.generateQrToken(authentication.getName(), sessionId));
    }

    @GetMapping("/{sessionId}/attendance")
    @PreAuthorize("hasRole('TEACHER')")
    public ResponseEntity<List<SessionAttendanceRow>> getSessionAttendance(
            Authentication authentication,
            @PathVariable Long sessionId
    ) {
        return ResponseEntity.ok(sessionService.getSessionAttendance(authentication.getName(), sessionId));
    }

    @PostMapping("/{sessionId}/manual-mark")
    @PreAuthorize("hasRole('TEACHER')")
    public ResponseEntity<SessionAttendanceRow> manualMarkAttendance(
            Authentication authentication,
            @PathVariable Long sessionId,
            @Valid @RequestBody ManualMarkRequest request
    ) {
        return ResponseEntity.ok(
                sessionService.manualMarkAttendance(authentication.getName(), sessionId, request)
        );
    }

    @GetMapping("/{sessionId}/failed-attempts")
    @PreAuthorize("hasRole('TEACHER')")
    public ResponseEntity<List<FailedAttemptRow>> getSessionFailedAttempts(
            Authentication authentication,
            @PathVariable Long sessionId
    ) {
        return ResponseEntity.ok(sessionService.getSessionFailedAttempts(authentication.getName(), sessionId));
    }

    @GetMapping("/active")
    public ResponseEntity<List<SessionResponse>> getActiveSessions() {
        return ResponseEntity.ok(sessionService.getActiveSessions());
    }
}
