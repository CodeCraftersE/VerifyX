package com.attendance.controller;

import com.attendance.dto.BiometricStatusResponse;
import com.attendance.dto.EnrollmentResponse;
import com.attendance.service.EnrollmentService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/enroll")
public class EnrollmentController {

    private final EnrollmentService enrollmentService;

    public EnrollmentController(EnrollmentService enrollmentService) {
        this.enrollmentService = enrollmentService;
    }

    @GetMapping("/status")
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<BiometricStatusResponse> getStatus(Authentication authentication) {
        return ResponseEntity.ok(enrollmentService.getEnrollmentStatus(authentication.getName()));
    }

    @PostMapping(value = "/face", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<EnrollmentResponse> enrollFace(
            Authentication authentication,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "reason", required = false) String reason
    ) {
        return ResponseEntity.ok(enrollmentService.enrollFace(authentication.getName(), file, reason));
    }

    @PostMapping(value = "/voice", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('STUDENT')")
    public ResponseEntity<EnrollmentResponse> enrollVoice(
            Authentication authentication,
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "reason", required = false) String reason
    ) {
        return ResponseEntity.ok(enrollmentService.enrollVoice(authentication.getName(), file, reason));
    }
}
