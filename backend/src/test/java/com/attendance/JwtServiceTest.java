package com.attendance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.attendance.entity.Role;
import com.attendance.entity.User;
import com.attendance.security.JwtService;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final String TEST_SECRET =
            "Y2hhbmdlLXRoaXMtdG8tYS1zdHJvbmctMjU2LWJpdC1zZWNyZXQta2V5LWZvci1haS1hdHRlbmRhbmNl";

    @Test
    void generatesAndValidatesTokenWithRoleClaim() {
        JwtService jwtService = new JwtService(TEST_SECRET, 60_000L);
        User teacher = new User("Dr. Rao", "rao@college.edu", "hashed", Role.TEACHER, null, null);
        teacher.setId(42L);

        String token = jwtService.generateToken(teacher);

        assertThat(jwtService.extractEmail(token)).isEqualTo("rao@college.edu");
        assertThat(jwtService.extractRole(token)).isEqualTo("TEACHER");
        assertThat(jwtService.extractUserId(token)).isEqualTo(42L);
        assertThat(jwtService.isTokenValid(token, "rao@college.edu")).isTrue();
        assertThat(jwtService.isTokenValid(token, "other@college.edu")).isFalse();
    }

    @Test
    void rejectsTamperedToken() {
        JwtService jwtService = new JwtService(TEST_SECRET, 60_000L);
        User student = new User("Asha", "asha@college.edu", "hashed", Role.STUDENT, null, null);
        student.setId(7L);

        String token = jwtService.generateToken(student);
        String tampered = token.substring(0, token.length() - 2) + "xx";

        assertThatThrownBy(() -> jwtService.extractEmail(tampered))
                .isInstanceOf(JwtException.class);
    }
}
