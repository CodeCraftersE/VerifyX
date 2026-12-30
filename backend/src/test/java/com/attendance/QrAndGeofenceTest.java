package com.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.attendance.client.AiServiceClient;
import com.attendance.dto.AttendanceResponse;
import com.attendance.dto.BiometricVerifyResult;
import com.attendance.dto.StartSessionRequest;
import com.attendance.dto.ValidateQrRequest;
import com.attendance.dto.ValidateQrResponse;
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
import com.attendance.service.AttendanceService;
import io.jsonwebtoken.Claims;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

class QrAndGeofenceTest {

    private static final String TEST_SECRET =
            "Y2hhbmdlLXRoaXMtdG8tYS1zdHJvbmctMjU2LWJpdC1zZWNyZXQta2V5LWZvci1haS1hdHRlbmRhbmNl";
    private static final Instant FIXED_NOW = Instant.parse("2026-12-29T07:00:00Z");

    private QrTokenService qrTokenService;
    private AttendanceRepository attendanceRepository;
    private ClassSessionRepository sessionRepository;
    private UserRepository userRepository;
    private FailedAttendanceAttemptRepository failedAttemptRepository;
    private AiServiceClient aiServiceClient;
    private AttendanceService attendanceService;

    private User student;
    private ClassSession session;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        qrTokenService = new QrTokenService(TEST_SECRET, fixedClock);
        attendanceRepository = mock(AttendanceRepository.class);
        sessionRepository = mock(ClassSessionRepository.class);
        userRepository = mock(UserRepository.class);
        failedAttemptRepository = mock(FailedAttendanceAttemptRepository.class);
        aiServiceClient = mock(AiServiceClient.class);
        attendanceService = new AttendanceService(
                attendanceRepository,
                sessionRepository,
                userRepository,
                failedAttemptRepository,
                qrTokenService,
                aiServiceClient
        );

        student = new User("Asha", "asha@college.edu", "hashed", Role.STUDENT, "[0.1,0.2]", "[0.3,0.4]");
        student.setId(2L);

        session = new ClassSession(1L, "AI Systems", 22.57260, 88.36390, 30.0, "session-secret-key", true);
        session.setId(10L);

        when(userRepository.findByEmail("asha@college.edu")).thenReturn(Optional.of(student));
        when(sessionRepository.findById(10L)).thenReturn(Optional.of(session));
    }

    @Test
    void startSessionRequestDefaultsRadiusTo30Meters() {
        StartSessionRequest request = new StartSessionRequest("AI Systems", 22.57, 88.36, null);
        assertThat(request.effectiveRadiusMeters()).isEqualTo(30.0);
    }

    @Test
    void validQrWithinGeofenceReturnsTwoMinuteVerificationToken() {
        String qrToken = qrTokenService.generateQrToken(10L, "session-secret-key", FIXED_NOW.toEpochMilli() - 5_000L);
        when(attendanceRepository.existsBySessionIdAndStudentId(10L, 2L)).thenReturn(false);

        // ~16.7m away (inside 30m default radius)
        ValidateQrRequest req = new ValidateQrRequest(qrToken, 22.57275, 88.36390);
        ValidateQrResponse resp = attendanceService.validateQr("asha@college.edu", req);

        assertThat(resp.valid()).isTrue();
        assertThat(resp.sessionId()).isEqualTo(10L);
        assertThat(resp.distanceMeters()).isLessThan(30.0);
        assertThat(resp.expiresInSeconds()).isEqualTo(120L);
        assertThat(resp.passphrase()).matches("\\d - \\d - \\d - \\d");

        Claims claims = qrTokenService.parseVerificationToken(resp.verificationToken());
        assertThat(claims.get("type", String.class)).isEqualTo("VERIFICATION");
        assertThat(claims.get("role")).isNull();
        assertThat(claims.get("sessionId", Number.class).longValue()).isEqualTo(10L);
        assertThat(claims.get("studentId", Number.class).longValue()).isEqualTo(2L);
        assertThat(claims.get("passphrase", String.class)).isEqualTo(resp.passphrase());
    }

    @Test
    void expiredQrTokenIsRejected() {
        String expired = qrTokenService.generateQrToken(
                10L,
                "session-secret-key",
                FIXED_NOW.toEpochMilli() - (QrTokenService.QR_TOKEN_TTL_MS + 1_000L)
        );
        ValidateQrRequest req = new ValidateQrRequest(expired, 22.57260, 88.36390);

        assertThatThrownBy(() -> attendanceService.validateQr("asha@college.edu", req))
                .isInstanceOf(ApiException.class)
                .extracting("status")
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        ArgumentCaptor<FailedAttendanceAttempt> captor = ArgumentCaptor.forClass(FailedAttendanceAttempt.class);
        verify(failedAttemptRepository).save(captor.capture());
        assertThat(captor.getValue().getStage()).isEqualTo("QR");
        assertThat(captor.getValue().getReason()).contains("expired");
    }

    @Test
    void tamperedQrTokenIsRejected() {
        String valid = qrTokenService.generateQrToken(10L, "session-secret-key", FIXED_NOW.toEpochMilli());
        String tampered = valid.substring(0, valid.length() - 2) + "ZZ";
        ValidateQrRequest req = new ValidateQrRequest(tampered, 22.57260, 88.36390);

        assertThatThrownBy(() -> attendanceService.validateQr("asha@college.edu", req))
                .isInstanceOf(ApiException.class)
                .extracting("status")
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void studentOutsideGeofenceIsRejected() {
        String qrToken = qrTokenService.generateQrToken(10L, "session-secret-key", FIXED_NOW.toEpochMilli());
        when(attendanceRepository.existsBySessionIdAndStudentId(10L, 2L)).thenReturn(false);

        // ~111m away (>30m radius)
        ValidateQrRequest req = new ValidateQrRequest(qrToken, 22.57360, 88.36390);

        assertThatThrownBy(() -> attendanceService.validateQr("asha@college.edu", req))
                .isInstanceOf(ApiException.class)
                .extracting("status")
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void duplicateAttendanceIsRejected() {
        String qrToken = qrTokenService.generateQrToken(10L, "session-secret-key", FIXED_NOW.toEpochMilli());
        when(attendanceRepository.existsBySessionIdAndStudentId(10L, 2L)).thenReturn(true);

        ValidateQrRequest req = new ValidateQrRequest(qrToken, 22.57260, 88.36390);

        assertThatThrownBy(() -> attendanceService.validateQr("asha@college.edu", req))
                .isInstanceOf(ApiException.class)
                .extracting("status")
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void marksPresentOnlyWhenBothFaceAndVoiceMatch() {
        String verificationToken = qrTokenService.generateVerificationToken("asha@college.edu", 2L, 10L, 14.256);
        MockMultipartFile face = new MockMultipartFile("faceImage", "face.jpg", "image/jpeg", "img".getBytes());
        MockMultipartFile voice = new MockMultipartFile("voiceAudio", "voice.webm", "audio/webm", "aud".getBytes());

        when(attendanceRepository.existsBySessionIdAndStudentId(10L, 2L)).thenReturn(false);
        when(aiServiceClient.verifyFace(eq(face), eq("[0.1,0.2]")))
                .thenReturn(new BiometricVerifyResult(true, 0.934, 0.45));
        when(aiServiceClient.verifyVoice(eq(voice), eq("[0.3,0.4]")))
                .thenReturn(new BiometricVerifyResult(true, 0.9592, 0.75));
        when(attendanceRepository.save(any(Attendance.class))).thenAnswer(inv -> {
            Attendance saved = inv.getArgument(0);
            saved.setId(99L);
            return saved;
        });

        AttendanceResponse resp = attendanceService.markAttendance("asha@college.edu", verificationToken, face, voice);

        assertThat(resp.status()).isEqualTo(AttendanceStatus.PRESENT);
        assertThat(resp.distanceMeters()).isEqualTo(14.26);
        assertThat(resp.faceScore()).isEqualTo(0.934);
        assertThat(resp.voiceScore()).isEqualTo(0.9592);
    }

    @Test
    void doesNotSaveAttendanceWhenVoiceFails() {
        String verificationToken = qrTokenService.generateVerificationToken("asha@college.edu", 2L, 10L, 12.0);
        MockMultipartFile face = new MockMultipartFile("faceImage", "face.jpg", "image/jpeg", "img".getBytes());
        MockMultipartFile voice = new MockMultipartFile("voiceAudio", "voice.webm", "audio/webm", "aud".getBytes());

        when(attendanceRepository.existsBySessionIdAndStudentId(10L, 2L)).thenReturn(false);
        when(aiServiceClient.verifyFace(eq(face), eq("[0.1,0.2]")))
                .thenReturn(new BiometricVerifyResult(true, 0.91, 0.45));
        when(aiServiceClient.verifyVoice(eq(voice), eq("[0.3,0.4]")))
                .thenReturn(new BiometricVerifyResult(false, 0.538, 0.75));

        assertThatThrownBy(() -> attendanceService.markAttendance("asha@college.edu", verificationToken, face, voice))
                .isInstanceOf(ApiException.class)
                .extracting("status")
                .isEqualTo(HttpStatus.FORBIDDEN);

        verify(attendanceRepository, never()).save(any());
    }

    @Test
    void doesNotSaveAttendanceWhenFaceFails() {
        String verificationToken = qrTokenService.generateVerificationToken("asha@college.edu", 2L, 10L, 12.0);
        MockMultipartFile face = new MockMultipartFile("faceImage", "face.jpg", "image/jpeg", "img".getBytes());
        MockMultipartFile voice = new MockMultipartFile("voiceAudio", "voice.webm", "audio/webm", "aud".getBytes());

        when(attendanceRepository.existsBySessionIdAndStudentId(10L, 2L)).thenReturn(false);
        when(aiServiceClient.verifyFace(eq(face), eq("[0.1,0.2]")))
                .thenReturn(new BiometricVerifyResult(false, 0.1681, 0.45));
        when(aiServiceClient.verifyVoice(eq(voice), eq("[0.3,0.4]")))
                .thenReturn(new BiometricVerifyResult(true, 0.92, 0.75));

        assertThatThrownBy(() -> attendanceService.markAttendance("asha@college.edu", verificationToken, face, voice))
                .isInstanceOf(ApiException.class)
                .extracting("status")
                .isEqualTo(HttpStatus.FORBIDDEN);

        verify(attendanceRepository, never()).save(any());
        ArgumentCaptor<FailedAttendanceAttempt> captor = ArgumentCaptor.forClass(FailedAttendanceAttempt.class);
        verify(failedAttemptRepository).save(captor.capture());
        assertThat(captor.getValue().getStage()).isEqualTo("FACE");
        assertThat(captor.getValue().getFaceScore()).isEqualTo(0.1681);
        assertThat(captor.getValue().getVoiceScore()).isEqualTo(0.92);
    }
}
