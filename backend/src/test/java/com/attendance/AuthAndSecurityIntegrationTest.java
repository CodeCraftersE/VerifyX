package com.attendance;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.attendance.controller.AttendanceController;
import com.attendance.controller.AuthController;
import com.attendance.controller.EnrollmentController;
import com.attendance.controller.SessionController;
import com.attendance.dto.AttendanceResponse;
import com.attendance.dto.AuthResponse;
import com.attendance.dto.EnrollmentResponse;
import com.attendance.dto.QrTokenResponse;
import com.attendance.dto.SessionResponse;
import com.attendance.dto.ValidateQrResponse;
import com.attendance.entity.AttendanceStatus;
import com.attendance.entity.Role;
import com.attendance.entity.User;
import com.attendance.security.CustomUserDetailsService;
import com.attendance.security.JwtAuthenticationFilter;
import com.attendance.security.JwtService;
import com.attendance.security.SecurityConfig;
import com.attendance.service.AttendanceService;
import com.attendance.service.AuthService;
import com.attendance.service.EnrollmentService;
import com.attendance.service.SessionService;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(controllers = {
        AuthController.class,
        SessionController.class,
        AttendanceController.class,
        EnrollmentController.class
})
@Import({SecurityConfig.class, JwtService.class, JwtAuthenticationFilter.class})
@TestPropertySource(properties = {
        "app.jwt.secret=Y2hhbmdlLXRoaXMtdG8tYS1zdHJvbmctMjU2LWJpdC1zZWNyZXQta2V5LWZvci1haS1hdHRlbmRhbmNl",
        "app.jwt.expiration-ms=3600000"
})
class AuthAndSecurityIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JwtService jwtService;

    @MockitoBean
    private AuthService authService;

    @MockitoBean
    private SessionService sessionService;

    @MockitoBean
    private AttendanceService attendanceService;

    @MockitoBean
    private EnrollmentService enrollmentService;

    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    private String teacherToken;
    private String studentToken;

    @BeforeEach
    void setUp() {
        User teacher = new User("Dr. Rao", "rao@college.edu", "hashed", Role.TEACHER, null, null);
        teacher.setId(1L);
        teacherToken = jwtService.generateToken(teacher);

        User student = new User("Asha", "asha@college.edu", "hashed", Role.STUDENT, "[0.1,0.2]", "[0.3,0.4]");
        student.setId(2L);
        studentToken = jwtService.generateToken(student);
    }

    @Test
    void registerAndLoginArePublic() throws Exception {
        when(authService.register(any()))
                .thenReturn(new AuthResponse(studentToken, 2L, "Asha", "asha@college.edu", Role.STUDENT));
        when(authService.login(any()))
                .thenReturn(new AuthResponse(teacherToken, 1L, "Dr. Rao", "rao@college.edu", Role.TEACHER));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "name": "Asha",
                                  "email": "asha@college.edu",
                                  "password": "password123",
                                  "role": "STUDENT",
                                  "faceEmbedding": "[0.1,0.2]",
                                  "voiceEmbedding": "[0.3,0.4]"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.role").value("STUDENT"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "email": "rao@college.edu",
                                  "password": "password123"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value(teacherToken))
                .andExpect(jsonPath("$.role").value("TEACHER"));
    }

    @Test
    void protectedRoutesRequireJwt() throws Exception {
        mockMvc.perform(post("/api/sessions/start")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"AI","teacherLat":22.57,"teacherLng":88.36,"radiusMeters":50}
                                """))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/attendance/mark")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"sessionId":10,"distanceMeters":12.3,"faceScore":0.92,"voiceScore":0.89}
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void onlyTeacherCanStartAndEndSessions() throws Exception {
        SessionResponse active = new SessionResponse(10L, 1L, "AI", 22.57, 88.36, 50.0, "secret", true, Instant.now());
        SessionResponse ended = new SessionResponse(10L, 1L, "AI", 22.57, 88.36, 50.0, "secret", false, Instant.now());

        when(sessionService.startSession(eq("rao@college.edu"), any())).thenReturn(active);
        when(sessionService.endSession(eq("rao@college.edu"), eq(10L))).thenReturn(ended);

        // Student forbidden
        mockMvc.perform(post("/api/sessions/start")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"AI","teacherLat":22.57,"teacherLng":88.36,"radiusMeters":50}
                                """))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/sessions/10/end")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        // Teacher allowed
        mockMvc.perform(post("/api/sessions/start")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"subject":"AI","teacherLat":22.57,"teacherLng":88.36,"radiusMeters":50}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(post("/api/sessions/10/end")
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void onlyStudentCanMarkAttendance() throws Exception {
        AttendanceResponse response = new AttendanceResponse(
                100L, 10L, 2L, AttendanceStatus.PRESENT, 12.3, 0.92, 0.89, Instant.now()
        );
        when(attendanceService.markAttendance(eq("asha@college.edu"), eq("verify-token"), any(), any(), any()))
                .thenReturn(response);

        MockMultipartFile face = new MockMultipartFile("faceImage", "face.jpg", "image/jpeg", "img".getBytes());
        MockMultipartFile voice = new MockMultipartFile("voiceAudio", "voice.webm", "audio/webm", "aud".getBytes());

        // Teacher forbidden
        mockMvc.perform(multipart("/api/attendance/mark")
                        .file(face)
                        .file(voice)
                        .param("verificationToken", "verify-token")
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isForbidden());

        // Student allowed
        mockMvc.perform(multipart("/api/attendance/mark")
                        .file(face)
                        .file(voice)
                        .param("verificationToken", "verify-token")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PRESENT"))
                .andExpect(jsonPath("$.studentId").value(2));
    }

    @Test
    void onlyStudentCanEnrollFaceAndVoice() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "sample.bin", "application/octet-stream", "data".getBytes());
        when(enrollmentService.enrollFace(eq("asha@college.edu"), any(), any()))
                .thenReturn(new EnrollmentResponse(true, "face", 512));
        when(enrollmentService.enrollVoice(eq("asha@college.edu"), any(), any()))
                .thenReturn(new EnrollmentResponse(true, "voice", 256));

        mockMvc.perform(multipart("/api/enroll/face")
                        .file(file)
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(multipart("/api/enroll/voice")
                        .file(file)
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isForbidden());

        mockMvc.perform(multipart("/api/enroll/face")
                        .file(file)
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.embeddingDimensions").value(512));

        mockMvc.perform(multipart("/api/enroll/voice")
                        .file(file)
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.embeddingDimensions").value(256));
    }

    @Test
    void qrTokenAndValidateQrRespectRoles() throws Exception {
        when(sessionService.generateQrToken(eq("rao@college.edu"), eq(10L)))
                .thenReturn(new QrTokenResponse(10L, "10.12345.sig", 12345L, 15L));
        when(attendanceService.validateQr(eq("asha@college.edu"), any()))
                .thenReturn(new ValidateQrResponse(true, 10L, 12.5, "verify-jwt", 120L));

        // Student cannot fetch teacher QR token
        mockMvc.perform(get("/api/sessions/10/qr-token")
                        .header("Authorization", "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        // Teacher can fetch QR token
        mockMvc.perform(get("/api/sessions/10/qr-token")
                        .header("Authorization", "Bearer " + teacherToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expiresInSeconds").value(15));

        // Teacher cannot validate student QR
        mockMvc.perform(post("/api/attendance/validate-qr")
                        .header("Authorization", "Bearer " + teacherToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"qrToken":"10.12345.sig","studentLat":22.57,"studentLng":88.36}
                                """))
                .andExpect(status().isForbidden());

        // Student can validate QR
        mockMvc.perform(post("/api/attendance/validate-qr")
                        .header("Authorization", "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"qrToken":"10.12345.sig","studentLat":22.57,"studentLng":88.36}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.expiresInSeconds").value(120))
                .andExpect(jsonPath("$.verificationToken").value("verify-jwt"));
    }
}
