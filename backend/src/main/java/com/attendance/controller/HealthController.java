package com.attendance.controller;

import com.attendance.client.AiServiceClient;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClientException;

@RestController
@RequestMapping("/api/health")
public class HealthController {

    private final AiServiceClient aiServiceClient;

    public HealthController(AiServiceClient aiServiceClient) {
        this.aiServiceClient = aiServiceClient;
    }

    @GetMapping("/ai")
    public ResponseEntity<Map<String, Object>> checkAiHealth() {
        try {
            Map<String, Object> aiResponse = aiServiceClient.checkHealth();
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("backend", "UP");
            payload.put("aiService", aiResponse);
            return ResponseEntity.ok(payload);
        } catch (RestClientException ex) {
            Map<String, Object> error = new LinkedHashMap<>();
            error.put("backend", "UP");
            error.put("aiService", "DOWN");
            error.put("error", ex.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(error);
        }
    }
}
