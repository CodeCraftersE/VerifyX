package com.attendance.service;

import com.attendance.dto.AdminDtos.AdminAttendanceRow;
import com.attendance.dto.AdminDtos.AdminCreateUserRequest;
import com.attendance.dto.AdminDtos.AdminOverviewResponse;
import com.attendance.dto.AdminDtos.AdminSessionRow;
import com.attendance.dto.AdminDtos.AdminUpdateAttendanceRequest;
import com.attendance.dto.AdminDtos.AdminUpdateSessionRequest;
import com.attendance.dto.AdminDtos.AdminUpdateUserRequest;
import com.attendance.dto.AdminDtos.AdminUserRow;
import com.attendance.dto.AdminDtos.SubjectReportRow;
import com.attendance.dto.BiometricStatusResponse.BiometricRequestRow;
import com.attendance.dto.FailedAttemptRow;
import com.attendance.entity.Attendance;
import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.BiometricUpdateRequest;
import com.attendance.entity.ClassSession;
import com.attendance.entity.FailedAttendanceAttempt;
import com.attendance.entity.Role;
import com.attendance.entity.User;
import com.attendance.exception.ApiException;
import com.attendance.repository.AttendanceRepository;
import com.attendance.repository.BiometricUpdateRequestRepository;
import com.attendance.repository.ClassSessionRepository;
import com.attendance.repository.FailedAttendanceAttemptRepository;
import com.attendance.repository.UserRepository;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminService {

    private final UserRepository userRepository;
    private final ClassSessionRepository sessionRepository;
    private final AttendanceRepository attendanceRepository;
    private final FailedAttendanceAttemptRepository failedAttemptRepository;
    private final BiometricUpdateRequestRepository biometricUpdateRequestRepository;
    private final BiometricMediaStorage mediaStorage;
    private final PasswordEncoder passwordEncoder;
    private final String allowedAdminEmail;

    public AdminService(
            UserRepository userRepository,
            ClassSessionRepository sessionRepository,
            AttendanceRepository attendanceRepository,
            FailedAttendanceAttemptRepository failedAttemptRepository,
            BiometricUpdateRequestRepository biometricUpdateRequestRepository,
            BiometricMediaStorage mediaStorage,
            PasswordEncoder passwordEncoder,
            @Value("${app.admin.email:admin@gmail.com}") String allowedAdminEmail
    ) {
        this.userRepository = userRepository;
        this.sessionRepository = sessionRepository;
        this.attendanceRepository = attendanceRepository;
        this.failedAttemptRepository = failedAttemptRepository;
        this.biometricUpdateRequestRepository = biometricUpdateRequestRepository;
        this.mediaStorage = mediaStorage;
        this.passwordEncoder = passwordEncoder;
        this.allowedAdminEmail = allowedAdminEmail.trim().toLowerCase();
    }

    public AdminOverviewResponse getOverview() {
        List<User> users = userRepository.findAll();
        List<ClassSession> sessions = sessionRepository.findAll();
        List<Attendance> attendance = attendanceRepository.findAll();
        List<FailedAttendanceAttempt> failures = failedAttemptRepository.findAll();

        long students = users.stream().filter(u -> u.getRole() == Role.STUDENT).count();
        long teachers = users.stream().filter(u -> u.getRole() == Role.TEACHER).count();
        long admins = users.stream().filter(u -> u.getRole() == Role.ADMIN).count();
        long activeSessions = sessions.stream().filter(ClassSession::isActive).count();
        long presentCount = attendance.stream().filter(a -> a.getStatus() == AttendanceStatus.PRESENT).count();
        long lateCount = attendance.stream().filter(a -> a.getStatus() == AttendanceStatus.LATE).count();

        double overallRate = (students == 0 || sessions.isEmpty())
                ? 0.0
                : round1(((presentCount + lateCount) * 100.0) / (students * sessions.size()));

        Map<Long, List<Attendance>> attBySession = attendance.stream()
                .collect(Collectors.groupingBy(Attendance::getSessionId));
        Map<Long, List<FailedAttendanceAttempt>> failBySession = failures.stream()
                .filter(f -> f.getSessionId() != null)
                .collect(Collectors.groupingBy(FailedAttendanceAttempt::getSessionId));

        Map<String, List<ClassSession>> sessionsBySubject = sessions.stream()
                .collect(Collectors.groupingBy(
                        s -> s.getSubject() == null || s.getSubject().isBlank() ? "General" : s.getSubject().trim(),
                        LinkedHashMap::new,
                        Collectors.toList()
                ));

        List<SubjectReportRow> bySubject = new ArrayList<>();
        for (Map.Entry<String, List<ClassSession>> entry : sessionsBySubject.entrySet()) {
            long sessCount = entry.getValue().size();
            long subjPresent = 0;
            long subjLate = 0;
            long subjFailed = 0;

            for (ClassSession s : entry.getValue()) {
                List<Attendance> sAtt = attBySession.getOrDefault(s.getId(), List.of());
                subjPresent += sAtt.stream().filter(a -> a.getStatus() == AttendanceStatus.PRESENT).count();
                subjLate += sAtt.stream().filter(a -> a.getStatus() == AttendanceStatus.LATE).count();
                subjFailed += failBySession.getOrDefault(s.getId(), List.of()).size();
            }

            long marked = subjPresent + subjLate;
            double rate = (students == 0 || sessCount == 0)
                    ? 0.0
                    : round1((marked * 100.0) / (students * sessCount));

            bySubject.add(new SubjectReportRow(entry.getKey(), sessCount, subjPresent, subjLate, marked, subjFailed, rate));
        }
        bySubject.sort(Comparator.comparing(SubjectReportRow::subject));

        return new AdminOverviewResponse(
                users.size(),
                students,
                teachers,
                admins,
                sessions.size(),
                activeSessions,
                attendance.size(),
                presentCount,
                lateCount,
                failures.size(),
                overallRate,
                bySubject
        );
    }

    // ---- Users ----

    public List<AdminUserRow> listUsers() {
        return userRepository.findAll().stream()
                .sorted(Comparator.comparing(User::getId))
                .map(this::toUserRow)
                .toList();
    }

    public AdminUserRow createUser(AdminCreateUserRequest req) {
        if (req.role() == Role.ADMIN) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Secondary admin accounts cannot be created."
            );
        }
        String email = req.email().trim().toLowerCase();
        if (userRepository.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email already exists: " + email);
        }
        User user = new User(
                req.name().trim(),
                email,
                passwordEncoder.encode(req.password()),
                req.role(),
                null,
                null
        );
        return toUserRow(userRepository.save(user));
    }

    public AdminUserRow updateUser(Long id, AdminUpdateUserRequest req) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));

        String newEmail = req.email().trim().toLowerCase();

        // Prevent creating a second ADMIN or transferring/demoting the sole designated admin
        if (user.getRole() == Role.ADMIN) {
            if (!newEmail.equals(allowedAdminEmail) || req.role() != Role.ADMIN) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "The designated admin account's email and role cannot be changed."
                );
            }
        } else if (req.role() == Role.ADMIN) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Cannot promote another user to ADMIN. Only the single designated admin account is allowed."
            );
        }

        if (!user.getEmail().equalsIgnoreCase(newEmail) && userRepository.existsByEmail(newEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email already in use: " + newEmail);
        }

        user.setName(req.name().trim());
        user.setEmail(newEmail);
        user.setRole(req.role());

        if (req.newPassword() != null && !req.newPassword().isBlank()) {
            if (req.newPassword().length() < 6) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "New password must be at least 6 characters");
            }
            user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        }

        return toUserRow(userRepository.save(user));
    }

    public AdminUserRow resetBiometrics(Long id, String modality) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));

        String mode = modality == null ? "all" : modality.trim().toLowerCase();
        switch (mode) {
            case "face" -> {
                mediaStorage.deleteQuietly(user.getFaceMediaPath());
                user.setFaceEmbedding(null);
                user.setFaceMediaPath(null);
            }
            case "voice" -> {
                mediaStorage.deleteQuietly(user.getVoiceMediaPath());
                user.setVoiceEmbedding(null);
                user.setVoiceMediaPath(null);
            }
            case "all" -> {
                mediaStorage.deleteQuietly(user.getFaceMediaPath());
                mediaStorage.deleteQuietly(user.getVoiceMediaPath());
                user.setFaceEmbedding(null);
                user.setVoiceEmbedding(null);
                user.setFaceMediaPath(null);
                user.setVoiceMediaPath(null);
            }
            default -> throw new ApiException(HttpStatus.BAD_REQUEST, "modality must be all, face, or voice");
        }
        return toUserRow(userRepository.save(user));
    }

    public AdminUserRow resetDevice(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));
        user.setRegisteredDeviceId(null);
        return toUserRow(userRepository.save(user));
    }

    @Transactional
    public void deleteUser(Long id) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));
        if (user.getRole() == Role.ADMIN) {
            throw new ApiException(HttpStatus.FORBIDDEN, "The designated admin account cannot be deleted.");
        }
        attendanceRepository.deleteAll(attendanceRepository.findByStudentId(id));
        failedAttemptRepository.deleteAll(failedAttemptRepository.findByStudentIdOrderByAttemptedAtDesc(id));
        userRepository.deleteById(id);
    }

    // ---- Sessions ----

    public List<AdminSessionRow> listSessions() {
        List<ClassSession> sessions = sessionRepository.findAll();
        Map<Long, User> usersById = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, Long> attCounts = attendanceRepository.findAll().stream()
                .collect(Collectors.groupingBy(Attendance::getSessionId, Collectors.counting()));
        Map<Long, Long> failCounts = failedAttemptRepository.findAll().stream()
                .filter(f -> f.getSessionId() != null)
                .collect(Collectors.groupingBy(FailedAttendanceAttempt::getSessionId, Collectors.counting()));

        return sessions.stream()
                .sorted(Comparator.comparing(ClassSession::getId).reversed())
                .map(s -> {
                    User t = usersById.get(s.getTeacherId());
                    return new AdminSessionRow(
                            s.getId(),
                            s.getTeacherId(),
                            t == null ? "Teacher #" + s.getTeacherId() : t.getName(),
                            s.getSubject(),
                            s.getTeacherLat(),
                            s.getTeacherLng(),
                            s.getRadiusMeters(),
                            s.effectiveLateAfterMinutes(),
                            s.isActive(),
                            s.getCreatedAt(),
                            attCounts.getOrDefault(s.getId(), 0L),
                            failCounts.getOrDefault(s.getId(), 0L)
                    );
                })
                .toList();
    }

    public AdminSessionRow updateSession(Long id, AdminUpdateSessionRequest req) {
        ClassSession s = sessionRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Session not found"));

        s.setSubject(req.subject().trim());
        s.setTeacherLat(req.teacherLat());
        s.setTeacherLng(req.teacherLng());
        s.setRadiusMeters(req.radiusMeters());
        s.setLateAfterMinutes(req.lateAfterMinutes());
        s.setActive(req.active());
        ClassSession saved = sessionRepository.save(s);

        User t = userRepository.findById(saved.getTeacherId()).orElse(null);
        long attCount = attendanceRepository.findBySessionId(saved.getId()).size();
        long failCount = failedAttemptRepository.findBySessionIdOrderByAttemptedAtDesc(saved.getId()).size();

        return new AdminSessionRow(
                saved.getId(),
                saved.getTeacherId(),
                t == null ? "Teacher #" + saved.getTeacherId() : t.getName(),
                saved.getSubject(),
                saved.getTeacherLat(),
                saved.getTeacherLng(),
                saved.getRadiusMeters(),
                saved.effectiveLateAfterMinutes(),
                saved.isActive(),
                saved.getCreatedAt(),
                attCount,
                failCount
        );
    }

    @Transactional
    public void deleteSession(Long id) {
        if (!sessionRepository.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Session not found");
        }
        attendanceRepository.deleteAll(attendanceRepository.findBySessionId(id));
        failedAttemptRepository.deleteAll(failedAttemptRepository.findBySessionIdOrderByAttemptedAtDesc(id));
        sessionRepository.deleteById(id);
    }

    // ---- Attendance ----

    public List<AdminAttendanceRow> listAttendance() {
        List<Attendance> records = attendanceRepository.findAll();
        Map<Long, User> usersById = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Map<Long, ClassSession> sessionsById = sessionRepository.findAll().stream()
                .collect(Collectors.toMap(ClassSession::getId, Function.identity()));

        return records.stream()
                .sorted(Comparator.comparing(Attendance::getId).reversed())
                .map(a -> toAttendanceRow(a, usersById.get(a.getStudentId()), sessionsById.get(a.getSessionId())))
                .toList();
    }

    public AdminAttendanceRow updateAttendance(Long id, AdminUpdateAttendanceRequest req) {
        Attendance a = attendanceRepository.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Attendance record not found"));

        a.setStatus(req.status());
        a.setDistanceMeters(req.distanceMeters());
        a.setFaceScore(req.faceScore());
        a.setVoiceScore(req.voiceScore());
        if (req.manualOverride() != null) {
            a.setManualOverride(req.manualOverride());
        }
        a.setOverrideReason(req.overrideReason());
        Attendance saved = attendanceRepository.save(a);

        User student = userRepository.findById(saved.getStudentId()).orElse(null);
        ClassSession session = sessionRepository.findById(saved.getSessionId()).orElse(null);
        return toAttendanceRow(saved, student, session);
    }

    public void deleteAttendance(Long id) {
        if (!attendanceRepository.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Attendance record not found");
        }
        attendanceRepository.deleteById(id);
    }

    // ---- Failed Attempts ----

    public List<FailedAttemptRow> listFailedAttempts() {
        Map<Long, User> usersById = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return failedAttemptRepository.findAll().stream()
                .sorted(Comparator.comparing(
                        FailedAttendanceAttempt::getAttemptedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())
                ))
                .map(att -> {
                    User student = usersById.get(att.getStudentId());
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

    public void deleteFailedAttempt(Long id) {
        if (!failedAttemptRepository.existsById(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "Failed attempt not found");
        }
        failedAttemptRepository.deleteById(id);
    }

    // ---- Biometric Update Requests (Approve / Reject) ----

    public List<BiometricRequestRow> listBiometricRequests() {
        Map<Long, User> usersById = userRepository.findAll().stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));

        return biometricUpdateRequestRepository.findAllByOrderByRequestedAtDesc().stream()
                .map(r -> toBiometricRequestRow(r, usersById.get(r.getStudentId())))
                .toList();
    }

    @Transactional
    public BiometricRequestRow approveBiometricRequest(Long requestId, String adminNote) {
        BiometricUpdateRequest req = biometricUpdateRequestRepository.findById(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Biometric update request not found"));

        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Request has already been reviewed (" + req.getStatus() + ")");
        }

        User student = userRepository.findById(req.getStudentId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Student not found"));

        if ("FACE".equalsIgnoreCase(req.getModality())) {
            student.setFaceEmbedding(req.getRequestedEmbedding());
            String promoted = mediaStorage.promoteRequestToCurrent(student.getId(), "FACE", req.getRequestedMediaPath());
            if (promoted != null) {
                student.setFaceMediaPath(promoted);
            }
        } else if ("VOICE".equalsIgnoreCase(req.getModality())) {
            student.setVoiceEmbedding(req.getRequestedEmbedding());
            String promoted = mediaStorage.promoteRequestToCurrent(student.getId(), "VOICE", req.getRequestedMediaPath());
            if (promoted != null) {
                student.setVoiceMediaPath(promoted);
            }
        } else {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Unsupported modality: " + req.getModality());
        }
        userRepository.save(student);

        req.setRequestedMediaPath(null);
        req.setStatus("APPROVED");
        req.setAdminNote(adminNote == null || adminNote.isBlank() ? "Approved by admin" : adminNote.trim());
        req.setReviewedAt(Instant.now());
        BiometricUpdateRequest saved = biometricUpdateRequestRepository.save(req);

        return toBiometricRequestRow(saved, student);
    }

    @Transactional
    public BiometricRequestRow rejectBiometricRequest(Long requestId, String adminNote) {
        BiometricUpdateRequest req = biometricUpdateRequestRepository.findById(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Biometric update request not found"));

        if (!"PENDING".equalsIgnoreCase(req.getStatus())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Request has already been reviewed (" + req.getStatus() + ")");
        }

        User student = userRepository.findById(req.getStudentId()).orElse(null);

        mediaStorage.deleteQuietly(req.getRequestedMediaPath());
        req.setRequestedMediaPath(null);
        req.setStatus("REJECTED");
        req.setAdminNote(adminNote == null || adminNote.isBlank() ? "Rejected by admin" : adminNote.trim());
        req.setReviewedAt(Instant.now());
        BiometricUpdateRequest saved = biometricUpdateRequestRepository.save(req);

        return toBiometricRequestRow(saved, student);
    }

    public record MediaPayload(byte[] bytes, String contentType) {
    }

    public MediaPayload loadCurrentUserMedia(Long userId, String modality) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User not found"));
        String filename = "VOICE".equalsIgnoreCase(modality)
                ? user.getVoiceMediaPath()
                : user.getFaceMediaPath();
        return new MediaPayload(
                mediaStorage.loadDecryptedBytes(filename),
                mediaStorage.guessContentType(filename, modality)
        );
    }

    public MediaPayload loadRequestedMedia(Long requestId) {
        BiometricUpdateRequest req = biometricUpdateRequestRepository.findById(requestId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Biometric update request not found"));
        String filename = req.getRequestedMediaPath();
        return new MediaPayload(
                mediaStorage.loadDecryptedBytes(filename),
                mediaStorage.guessContentType(filename, req.getModality())
        );
    }

    private BiometricRequestRow toBiometricRequestRow(BiometricUpdateRequest r, User student) {
        boolean hasOld = student != null && ("VOICE".equalsIgnoreCase(r.getModality())
                ? student.getVoiceMediaPath() != null && !student.getVoiceMediaPath().isBlank()
                : student.getFaceMediaPath() != null && !student.getFaceMediaPath().isBlank());
        boolean hasNew = r.getRequestedMediaPath() != null && !r.getRequestedMediaPath().isBlank();
        return new BiometricRequestRow(
                r.getId(),
                r.getStudentId(),
                student == null ? "Student #" + r.getStudentId() : student.getName(),
                student == null ? "" : student.getEmail(),
                r.getModality(),
                r.getSimilarityToExisting(),
                r.getReason(),
                r.getStatus(),
                r.getAdminNote(),
                hasOld,
                hasNew,
                r.getRequestedAt(),
                r.getReviewedAt()
        );
    }

    private AdminUserRow toUserRow(User u) {
        return new AdminUserRow(
                u.getId(),
                u.getName(),
                u.getEmail(),
                u.getRole(),
                u.getFaceEmbedding() != null && !u.getFaceEmbedding().isBlank(),
                u.getVoiceEmbedding() != null && !u.getVoiceEmbedding().isBlank(),
                u.getRegisteredDeviceId() != null && !u.getRegisteredDeviceId().isBlank()
        );
    }

    private AdminAttendanceRow toAttendanceRow(Attendance a, User student, ClassSession session) {
        return new AdminAttendanceRow(
                a.getId(),
                a.getSessionId(),
                session == null ? "Session #" + a.getSessionId() : session.getSubject(),
                a.getStudentId(),
                student == null ? "Student #" + a.getStudentId() : student.getName(),
                student == null ? "" : student.getEmail(),
                a.getStatus(),
                a.getDistanceMeters(),
                a.getFaceScore(),
                a.getVoiceScore(),
                a.isManualOverride(),
                a.getOverrideReason(),
                a.getMarkedAt()
        );
    }

    private double round1(double val) {
        return Math.round(val * 10.0) / 10.0;
    }
}
