package com.attendance.service;

import com.attendance.dto.FailedAttemptRow;
import com.attendance.dto.ManualMarkRequest;
import com.attendance.dto.QrTokenResponse;
import com.attendance.dto.SessionAttendanceRow;
import com.attendance.dto.SessionResponse;
import com.attendance.dto.StartSessionRequest;
import com.attendance.entity.Attendance;
import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.ClassSession;
import com.attendance.entity.FailedAttendanceAttempt;
import com.attendance.entity.Role;
import com.attendance.entity.User;
import com.attendance.exception.ApiException;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.ClassSessionRepository;
import com.attendance.repository.FailedAttendanceAttemptRepository;
import com.attendance.repository.UserRepository;
import com.attendance.security.QrTokenService;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class SessionService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final ClassSessionRepository sessionRepository;
    private final UserRepository userRepository;
    private final AttendanceRepository attendanceRepository;
    private final FailedAttendanceAttemptRepository failedAttemptRepository;
    private final QrTokenService qrTokenService;

    public SessionService(
            ClassSessionRepository sessionRepository,
            UserRepository userRepository,
            AttendanceRepository attendanceRepository,
            FailedAttendanceAttemptRepository failedAttemptRepository,
            QrTokenService qrTokenService
    ) {
        this.sessionRepository = sessionRepository;
        this.userRepository = userRepository;
        this.attendanceRepository = attendanceRepository;
        this.failedAttemptRepository = failedAttemptRepository;
        this.qrTokenService = qrTokenService;
    }

    public SessionResponse startSession(String teacherEmail, StartSessionRequest request) {
        User teacher = userRepository.findByEmail(teacherEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Teacher account not found"));

        ClassSession session = new ClassSession(
                teacher.getId(),
                request.subject().trim(),
                request.teacherLat(),
                request.teacherLng(),
                request.effectiveRadiusMeters(),
                generateQrSecretKey(),
                true
        );
        session.setLateAfterMinutes(request.effectiveLateAfterMinutes());

        return SessionResponse.from(sessionRepository.save(session));
    }

    public QrTokenResponse generateQrToken(String teacherEmail, Long sessionId) {
        User teacher = userRepository.findByEmail(teacherEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Teacher account not found"));

        ClassSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Session not found"));

        if (!session.getTeacherId().equals(teacher.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You can only generate QR tokens for your own sessions");
        }

        if (!session.isActive()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Cannot generate QR token for an ended session");
        }

        long issuedAt = System.currentTimeMillis();
        String qrToken = qrTokenService.generateQrToken(session.getId(), session.getQrSecretKey(), issuedAt);
        return new QrTokenResponse(
                session.getId(),
                qrToken,
                issuedAt,
                QrTokenService.QR_TOKEN_TTL_SECONDS
        );
    }

    public SessionResponse endSession(String teacherEmail, Long sessionId) {
        User teacher = userRepository.findByEmail(teacherEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Teacher account not found"));

        ClassSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Session not found"));

        if (!session.getTeacherId().equals(teacher.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You can only end your own sessions");
        }

        session.setActive(false);
        return SessionResponse.from(sessionRepository.save(session));
    }

    public List<SessionAttendanceRow> getSessionAttendance(String teacherEmail, Long sessionId) {
        User teacher = userRepository.findByEmail(teacherEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Teacher account not found"));

        ClassSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Session not found"));

        if (!session.getTeacherId().equals(teacher.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You can only view attendance for your own sessions");
        }

        List<Attendance> records = attendanceRepository.findBySessionId(sessionId);
        List<Long> studentIds = records.stream().map(Attendance::getStudentId).distinct().toList();
        Map<Long, User> studentsById = userRepository.findAllById(studentIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return records.stream()
                .map(rec -> {
                    User student = studentsById.get(rec.getStudentId());
                    return new SessionAttendanceRow(
                            rec.getId(),
                            rec.getStudentId(),
                            student == null ? "Student #" + rec.getStudentId() : student.getName(),
                            student == null ? "" : student.getEmail(),
                            rec.getStatus(),
                            rec.getDistanceMeters(),
                            rec.getFaceScore(),
                            rec.getVoiceScore(),
                            rec.isManualOverride(),
                            rec.getOverrideReason(),
                            rec.getMarkedAt()
                    );
                })
                .toList();
    }

    public SessionAttendanceRow manualMarkAttendance(
            String teacherEmail,
            Long sessionId,
            ManualMarkRequest request
    ) {
        User teacher = userRepository.findByEmail(teacherEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Teacher account not found"));

        ClassSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Session not found"));

        if (!session.getTeacherId().equals(teacher.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You can only override attendance for your own sessions");
        }

        String normalizedEmail = request.studentEmail().trim().toLowerCase();
        User student = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Student not found: " + normalizedEmail));

        if (student.getRole() != Role.STUDENT) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Manual override can only be applied to STUDENT accounts");
        }

        AttendanceStatus targetStatus = request.effectiveStatus();
        if (targetStatus != AttendanceStatus.PRESENT && targetStatus != AttendanceStatus.LATE) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Status must be PRESENT or LATE");
        }

        Attendance attendance = attendanceRepository
                .findBySessionIdAndStudentId(session.getId(), student.getId())
                .orElseGet(() -> new Attendance(session.getId(), student.getId(), targetStatus, null, null, null));

        attendance.setStatus(targetStatus);
        attendance.setManualOverride(true);
        attendance.setOverrideReason(request.reason().trim());

        Attendance saved = attendanceRepository.save(attendance);
        return new SessionAttendanceRow(
                saved.getId(),
                student.getId(),
                student.getName(),
                student.getEmail(),
                saved.getStatus(),
                saved.getDistanceMeters(),
                saved.getFaceScore(),
                saved.getVoiceScore(),
                saved.isManualOverride(),
                saved.getOverrideReason(),
                saved.getMarkedAt()
        );
    }

    public List<FailedAttemptRow> getSessionFailedAttempts(String teacherEmail, Long sessionId) {
        User teacher = userRepository.findByEmail(teacherEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Teacher account not found"));

        ClassSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Session not found"));

        if (!session.getTeacherId().equals(teacher.getId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "You can only view failed attempts for your own sessions");
        }

        List<FailedAttendanceAttempt> attempts = failedAttemptRepository.findBySessionIdOrderByAttemptedAtDesc(sessionId);
        List<Long> studentIds = attempts.stream().map(FailedAttendanceAttempt::getStudentId).distinct().toList();
        Map<Long, User> studentsById = userRepository.findAllById(studentIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return attempts.stream()
                .map(att -> {
                    User student = studentsById.get(att.getStudentId());
                    return new FailedAttemptRow(
                            att.getId(),
                            att.getSessionId(),
                            att.getStudentId(),
                            student == null ? "Student #" + att.getStudentId() : student.getName(),
                            student == null ? "" : student.getEmail(),
                            att.getStage(),
                            att.getReason(),
                            att.getDistanceMeters(),
                            att.getFaceScore(),
                            att.getVoiceScore(),
                            att.getAttemptedAt()
                    );
                })
                .toList();
    }

    public List<SessionResponse> getActiveSessions() {
        return sessionRepository.findByActiveTrue().stream()
                .map(SessionResponse::from)
                .toList();
    }

    private String generateQrSecretKey() {
        byte[] bytes = new byte[32];
        SECURE_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
