package com.attendance.controller;

import com.attendance.dto.AttendanceResponse;
import com.attendance.dto.StudentHistoryResponse;
import com.attendance.dto.ValidateQrRequest;
import com.attendance.dto.ValidateQrResponse;
import com.attendance.service.AttendanceService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/attendance")
public class AttendanceController {

    private final AttendanceService attendanceService;

    public AttendanceController(AttendanceService attendanceService) {
        this.attendanceService = attendanceService;
    }

    @PostMapping("/validate-qr")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<ValidateQrResponse> validateQr(
            Authentication authentication,
            @Valid @RequestBody ValidateQrRequest request
    ) {
        return ResponseEntity.ok(attendanceService.validateQr(authentication.getName(), request));
    }

    @PostMapping(value = "/mark", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<AttendanceResponse> markAttendance(
            Authentication authentication,
            @RequestParam("verificationToken") String verificationToken,
            @RequestPart("faceImage") MultipartFile faceImage,
            @RequestPart(value = "faceImage2", required = false) MultipartFile faceImage2,
            @RequestPart("voiceAudio") MultipartFile voiceAudio
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(attendanceService.markAttendance(
                        authentication.getName(),
                        verificationToken,
                        faceImage,
                        faceImage2,
                        voiceAudio
                ));
    }

    @GetMapping("/my-history")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<StudentHistoryResponse> getMyHistory(Authentication authentication) {
        return ResponseEntity.ok(attendanceService.getStudentHistory(authentication.getName()));
    }
}
