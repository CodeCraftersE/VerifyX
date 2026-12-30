package com.attendance.service;

import com.attendance.client.AiServiceClient;
import com.attendance.dto.AttendanceResponse;
import com.attendance.dto.BiometricVerifyResult;
import com.attendance.dto.LivenessVerifyResult;
import com.attendance.dto.StudentHistoryResponse;
import com.attendance.dto.ValidateQrRequest;
import com.attendance.dto.ValidateQrResponse;
import com.attendance.entity.Attendance;
import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.ClassSession;
import com.attendance.entity.FailedAttendanceAttempt;
import com.attendance.entity.User;
import com.attendance.exception.ApiException;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.ClassSessionRepository;
import com.attendance.repository.FailedAttendanceAttemptRepository;
import com.attendance.repository.UserRepository;
import com.attendance.security.QrTokenService;
import com.attendance.util.GeoUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class AttendanceService {

    private final AttendanceRepository attendanceRepository;
    private final ClassSessionRepository sessionRepository;
    private final UserRepository userRepository;
    private final FailedAttendanceAttemptRepository failedAttemptRepository;
    private final QrTokenService qrTokenService;
    private final AiServiceClient aiServiceClient;

    public AttendanceService(
            AttendanceRepository attendanceRepository,
            ClassSessionRepository sessionRepository,
            UserRepository userRepository,
            FailedAttendanceAttemptRepository failedAttemptRepository,
            QrTokenService qrTokenService,
            AiServiceClient aiServiceClient
    ) {
        this.attendanceRepository = attendanceRepository;
        this.sessionRepository = sessionRepository;
        this.userRepository = userRepository;
        this.failedAttemptRepository = failedAttemptRepository;
        this.qrTokenService = qrTokenService;
        this.aiServiceClient = aiServiceClient;
    }

    public ValidateQrResponse validateQr(String studentEmail, ValidateQrRequest request) {
        User student = userRepository.findByEmail(studentEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Student account not found"));

        QrTokenService.ParsedQrToken parsed;
        try {
            parsed = qrTokenService.parseQrToken(request.qrToken());
        } catch (IllegalArgumentException ex) {
            String reason = "Invalid QR token: " + ex.getMessage();
            recordFailure(null, student.getId(), "QR", reason, null, null, null);
            throw new ApiException(HttpStatus.BAD_REQUEST, reason);
        }

        ClassSession session = sessionRepository.findById(parsed.sessionId())
                .orElseThrow(() -> {
                    recordFailure(parsed.sessionId(), student.getId(), "QR", "Session not found", null, null, null);
                    return new ApiException(HttpStatus.NOT_FOUND, "Session not found");
                });

        if (!session.isActive()) {
            String reason = "Class session is no longer active";
            recordFailure(session.getId(), student.getId(), "QR", reason, null, null, null);
            throw new ApiException(HttpStatus.BAD_REQUEST, reason);
        }

        // 1. Reject invalid or expired (>35s / 15s old) QR token
        if (!qrTokenService.isQrTokenValid(parsed, session.getQrSecretKey())) {
            String reason = "QR token is invalid or expired";
            recordFailure(session.getId(), student.getId(), "QR", reason, null, null, null);
            throw new ApiException(HttpStatus.UNAUTHORIZED, reason);
        }

        // 2. Reject if student already marked attendance for this session
        if (attendanceRepository.existsBySessionIdAndStudentId(session.getId(), student.getId())) {
            String reason = "Attendance already marked for this session";
            recordFailure(session.getId(), student.getId(), "DUPLICATE", reason, null, null, null);
            throw new ApiException(HttpStatus.CONFLICT, reason);
        }

        // 3. Reject if student is farther than radiusMeters from teacher
        double distanceMeters = GeoUtils.haversineDistanceMeters(
                session.getTeacherLat(),
                session.getTeacherLng(),
                request.studentLat(),
                request.studentLng()
        );
        double roundedDistance = Math.round(distanceMeters * 100.0) / 100.0;
        if (distanceMeters > session.getRadiusMeters()) {
            String reason = String.format(
                    "Outside classroom geofence (%.1f m away, allowed %.1f m)",
                    distanceMeters,
                    session.getRadiusMeters()
            );
            recordFailure(session.getId(), student.getId(), "GPS", reason, roundedDistance, null, null);
            throw new ApiException(HttpStatus.FORBIDDEN, reason);
        }

        String passphrase = qrTokenService.generatePassphrase();
        String livenessDirection = qrTokenService.generateLivenessDirection();
        String verificationToken = qrTokenService.generateVerificationToken(
                student.getEmail(),
                student.getId(),
                session.getId(),
                distanceMeters,
                passphrase,
                livenessDirection
        );

        return new ValidateQrResponse(
                true,
                session.getId(),
                roundedDistance,
                verificationToken,
                QrTokenService.VERIFICATION_TOKEN_TTL_SECONDS,
                passphrase,
                livenessDirection
        );
    }

    public AttendanceResponse markAttendance(
            String studentEmail,
            String verificationToken,
            MultipartFile faceImage,
            MultipartFile voiceAudio
    ) {
        return markAttendance(studentEmail, verificationToken, faceImage, null, voiceAudio);
    }

    public AttendanceResponse markAttendance(
            String studentEmail,
            String verificationToken,
            MultipartFile faceImage,
            MultipartFile faceImage2,
            MultipartFile voiceAudio
    ) {
        User student = userRepository.findByEmail(studentEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Student account not found"));

        // 1. Validate the temporary 2-minute verificationToken
        Claims claims;
        try {
            claims = qrTokenService.parseVerificationToken(verificationToken);
        } catch (JwtException | IllegalArgumentException ex) {
            String reason = "Verification token is invalid or expired";
            recordFailure(null, student.getId(), "TOKEN", reason, null, null, null);
            throw new ApiException(HttpStatus.UNAUTHORIZED, reason);
        }

        String tokenType = claims.get("type", String.class);
        Long tokenStudentId = claims.get("studentId", Number.class) == null
                ? null
                : claims.get("studentId", Number.class).longValue();
        Long sessionId = claims.get("sessionId", Number.class) == null
                ? null
                : claims.get("sessionId", Number.class).longValue();
        Double distanceMeters = claims.get("distanceMeters", Number.class) == null
                ? null
                : claims.get("distanceMeters", Number.class).doubleValue();
        String passphrase = claims.get("passphrase", String.class);
        String livenessDirection = claims.get("livenessDirection", String.class);
        double roundedDistance = distanceMeters == null ? 0.0 : Math.round(distanceMeters * 100.0) / 100.0;

        if (!"VERIFICATION".equals(tokenType)
                || sessionId == null
                || !student.getEmail().equals(claims.getSubject())
                || !student.getId().equals(tokenStudentId)) {
            String reason = "Verification token does not match logged-in student";
            recordFailure(sessionId, student.getId(), "TOKEN", reason, roundedDistance, null, null);
            throw new ApiException(HttpStatus.FORBIDDEN, reason);
        }

        // 2. Confirm session is still active and student has not already marked attendance
        ClassSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> {
                    recordFailure(sessionId, student.getId(), "SESSION", "Session not found", roundedDistance, null, null);
                    return new ApiException(HttpStatus.NOT_FOUND, "Session not found");
                });

        if (!session.isActive()) {
            String reason = "Class session is no longer active";
            recordFailure(session.getId(), student.getId(), "SESSION", reason, roundedDistance, null, null);
            throw new ApiException(HttpStatus.BAD_REQUEST, reason);
        }

        if (attendanceRepository.existsBySessionIdAndStudentId(session.getId(), student.getId())) {
            String reason = "Attendance already marked for this session";
            recordFailure(session.getId(), student.getId(), "DUPLICATE", reason, roundedDistance, null, null);
            throw new ApiException(HttpStatus.CONFLICT, reason);
        }

        // 3. Ensure student has enrolled both face and voice embeddings
        if (student.getFaceEmbedding() == null || student.getFaceEmbedding().isBlank()) {
            String reason = "Face embedding not enrolled. Call /api/enroll/face first.";
            recordFailure(session.getId(), student.getId(), "BIOMETRIC", reason, roundedDistance, null, null);
            throw new ApiException(HttpStatus.BAD_REQUEST, reason);
        }
        if (student.getVoiceEmbedding() == null || student.getVoiceEmbedding().isBlank()) {
            String reason = "Voice embedding not enrolled. Call /api/enroll/voice first.";
            recordFailure(session.getId(), student.getId(), "BIOMETRIC", reason, roundedDistance, null, null);
            throw new ApiException(HttpStatus.BAD_REQUEST, reason);
        }

        // 4. Verify live face (2-frame directional head-turn + anti-spoof if faceImage2 provided) and live voice via FastAPI
        BiometricVerifyResult faceResult;
        boolean livenessFailed = false;
        boolean spoofDetected = false;
        String livenessDetail = null;
        try {
            if (faceImage2 != null && !faceImage2.isEmpty()) {
                LivenessVerifyResult liveness = aiServiceClient.verifyFaceLiveness(
                        faceImage,
                        faceImage2,
                        student.getFaceEmbedding(),
                        livenessDirection
                );
                spoofDetected = liveness.spoofDetected();
                livenessFailed = !liveness.livenessPassed();
                livenessDetail = liveness.detail();
                faceResult = new BiometricVerifyResult(liveness.match(), liveness.score(), liveness.threshold());
            } else {
                faceResult = aiServiceClient.verifyFace(faceImage, student.getFaceEmbedding());
            }
        } catch (ApiException ex) {
            recordFailure(session.getId(), student.getId(), "AI_ERROR", ex.getMessage(), roundedDistance, null, null);
            throw ex;
        }
        BiometricVerifyResult voiceResult;
        try {
            voiceResult = aiServiceClient.verifyVoice(voiceAudio, student.getVoiceEmbedding());
        } catch (ApiException ex) {
            recordFailure(
                    session.getId(),
                    student.getId(),
                    "AI_ERROR",
                    ex.getMessage(),
                    roundedDistance,
                    faceResult.score(),
                    null
            );
            throw ex;
        }

        // 5. Mark PRESENT/LATE only if anti-spoofing, liveness, face, AND voice ALL pass
        if (spoofDetected || livenessFailed) {
            String stage = spoofDetected ? "SPOOF" : "LIVENESS";
            String reason = livenessDetail == null || livenessDetail.isBlank()
                    ? (spoofDetected
                        ? "Possible phone screen / printed photo spoof detected"
                        : "Liveness check failed: head movement not detected between Frame 1 and Frame 2")
                    : livenessDetail;
            recordFailure(
                    session.getId(),
                    student.getId(),
                    stage,
                    reason,
                    roundedDistance,
                    faceResult.score(),
                    voiceResult.score()
            );
            throw new ApiException(HttpStatus.FORBIDDEN, reason);
        }

        if (!faceResult.match() || !voiceResult.match()) {
            String stage;
            if (!faceResult.match() && !voiceResult.match()) {
                stage = "FACE_AND_VOICE";
            } else if (!faceResult.match()) {
                stage = "FACE";
            } else {
                stage = "VOICE";
            }
            String reason = String.format(
                    "Biometric verification failed (face match=%s score=%.4f, voice match=%s score=%.4f)",
                    faceResult.match(),
                    faceResult.score(),
                    voiceResult.match(),
                    voiceResult.score()
            );
            recordFailure(
                    session.getId(),
                    student.getId(),
                    stage,
                    reason,
                    roundedDistance,
                    faceResult.score(),
                    voiceResult.score()
            );
            throw new ApiException(HttpStatus.FORBIDDEN, reason);
        }

        AttendanceStatus resolvedStatus = AttendanceStatus.PRESENT;
        if (session.getCreatedAt() != null) {
            Instant lateCutoff = session.getCreatedAt().plus(Duration.ofMinutes(session.effectiveLateAfterMinutes()));
            if (Instant.now().isAfter(lateCutoff)) {
                resolvedStatus = AttendanceStatus.LATE;
            }
        }

        Attendance attendance = new Attendance(
                session.getId(),
                student.getId(),
                resolvedStatus,
                roundedDistance,
                faceResult.score(),
                voiceResult.score()
        );
        attendance.setPassphraseUsed(passphrase);

        return AttendanceResponse.from(attendanceRepository.save(attendance));
    }

    public StudentHistoryResponse getStudentHistory(String studentEmail) {
        User student = userRepository.findByEmail(studentEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Student account not found"));

        List<ClassSession> allSessions = sessionRepository.findAll();
        Map<Long, Attendance> attendanceBySession = attendanceRepository.findByStudentId(student.getId()).stream()
                .collect(Collectors.toMap(Attendance::getSessionId, Function.identity(), (a, b) -> a));

        Map<String, List<ClassSession>> sessionsBySubject = allSessions.stream()
                .collect(Collectors.groupingBy(
                        s -> s.getSubject() == null || s.getSubject().isBlank() ? "General" : s.getSubject().trim(),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        List<StudentHistoryResponse.SubjectSummary> bySubject = new ArrayList<>();
        long overallTotal = 0;
        long overallAttended = 0;
        long overallLate = 0;

        for (Map.Entry<String, List<ClassSession>> entry : sessionsBySubject.entrySet()) {
            long total = entry.getValue().size();
            long attended = 0;
            long late = 0;

            for (ClassSession s : entry.getValue()) {
                Attendance a = attendanceBySession.get(s.getId());
                if (a != null && (a.getStatus() == AttendanceStatus.PRESENT || a.getStatus() == AttendanceStatus.LATE)) {
                    attended++;
                    if (a.getStatus() == AttendanceStatus.LATE) {
                        late++;
                    }
                }
            }

            overallTotal += total;
            overallAttended += attended;
            overallLate += late;
            bySubject.add(buildSummary(entry.getKey(), total, attended, late));
        }

        bySubject.sort(Comparator.comparing(StudentHistoryResponse.SubjectSummary::subject));
        StudentHistoryResponse.SubjectSummary overall = buildSummary("Overall", overallTotal, overallAttended, overallLate);

        List<StudentHistoryResponse.HistoryRecord> recentRecords = allSessions.stream()
                .sorted(Comparator.comparing(
                        ClassSession::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())
                ))
                .limit(50)
                .map(s -> {
                    Attendance a = attendanceBySession.get(s.getId());
                    String status = (a == null) ? "ABSENT" : a.getStatus().name();
                    return new StudentHistoryResponse.HistoryRecord(
                            s.getId(),
                            s.getSubject(),
                            s.getCreatedAt() == null ? null : s.getCreatedAt().toString(),
                            status,
                            a == null ? null : a.getDistanceMeters(),
                            a == null ? null : a.getFaceScore(),
                            a == null ? null : a.getVoiceScore(),
                            a != null && a.isManualOverride(),
                            a == null ? null : a.getOverrideReason()
                    );
                })
                .toList();

        return new StudentHistoryResponse(overall, bySubject, recentRecords);
    }

    private StudentHistoryResponse.SubjectSummary buildSummary(
            String subject,
            long total,
            long attended,
            long late
    ) {
        long missed = Math.max(0, total - attended);
        double pct = total == 0 ? 100.0 : Math.round((attended * 1000.0) / total) / 10.0;
        boolean below = total > 0 && pct < 75.0;
        // (attended + x) / (total + x) >= 0.75  =>  x >= 3*total - 4*attended
        long needed = below ? Math.max(0, (3 * total) - (4 * attended)) : 0;
        return new StudentHistoryResponse.SubjectSummary(subject, total, attended, late, missed, pct, below, needed);
    }

    private void recordFailure(
            Long sessionId,
            Long studentId,
            String stage,
            String reason,
            Double distanceMeters,
            Double faceScore,
            Double voiceScore
    ) {
        String safeReason = (reason == null || reason.isBlank()) ? "Verification failed" : reason;
        if (safeReason.length() > 500) {
            safeReason = safeReason.substring(0, 500);
        }
        failedAttemptRepository.save(new FailedAttendanceAttempt(
                sessionId,
                studentId,
                stage,
                safeReason,
                distanceMeters,
                faceScore,
                voiceScore
        ));
    }
}
