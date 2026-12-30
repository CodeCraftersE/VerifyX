package com.attendance;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.attendance.client.AiServiceClient;
import com.attendance.controller.HealthController;
import com.attendance.security.CustomUserDetailsService;
import com.attendance.security.JwtAuthenticationFilter;
import com.attendance.security.JwtService;
import com.attendance.security.SecurityConfig;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.ResourceAccessException;

@WebMvcTest(controllers = HealthController.class)
@Import({SecurityConfig.class, JwtService.class, JwtAuthenticationFilter.class})
@TestPropertySource(properties = {
        "app.jwt.secret=Y2hhbmdlLXRoaXMtdG8tYS1zdHJvbmctMjU2LWJpdC1zZWNyZXQta2V5LWZvci1haS1hdHRlbmRhbmNl",
        "app.jwt.expiration-ms=3600000"
})
class HealthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AiServiceClient aiServiceClient;

    @MockitoBean
    private CustomUserDetailsService userDetailsService;

    @Test
    void returnsUpWhenAiServiceResponds() throws Exception {
        when(aiServiceClient.checkHealth()).thenReturn(Map.of(
                "status", "UP",
                "service", "ai-service"
        ));

        mockMvc.perform(get("/api/health/ai"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.backend").value("UP"))
                .andExpect(jsonPath("$.aiService.status").value("UP"))
                .andExpect(jsonPath("$.aiService.service").value("ai-service"));
    }

    @Test
    void returns503WhenAiServiceIsUnreachable() throws Exception {
        when(aiServiceClient.checkHealth())
                .thenThrow(new ResourceAccessException("Connection refused"));

        mockMvc.perform(get("/api/health/ai"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.backend").value("UP"))
                .andExpect(jsonPath("$.aiService").value("DOWN"));
    }
}
