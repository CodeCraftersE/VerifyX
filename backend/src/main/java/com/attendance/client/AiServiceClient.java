package com.attendance.client;

import com.attendance.dto.BiometricVerifyResult;
import com.attendance.dto.LivenessVerifyResult;
import com.attendance.exception.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.multipart.MultipartFile;

/**
 * HTTP client for communicating with the Python FastAPI AI verification service.
 */
@Component
public class AiServiceClient {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    private final RestClient restClient;
    private final ObjectMapper objectMapper;
    private final String baseUrl;

    public AiServiceClient(
            @Value("${ai.service.base-url:http://localhost:8000}") String baseUrl,
            ObjectMapper objectMapper
    ) {
        this.baseUrl = baseUrl;
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .build();
        this.objectMapper = objectMapper;
    }

    /**
     * Calls GET /health on the Python FastAPI microservice.
     */
    public Map<String, Object> checkHealth() {
        Map<String, Object> body = restClient.get()
                .uri("/health")
                .retrieve()
                .body(MAP_TYPE);

        return body == null ? Map.of("status", "UNKNOWN") : body;
    }

    public List<Double> enrollFace(MultipartFile image) {
        return callEnroll("/face/enroll", image, "face");
    }

    public List<Double> enrollVoice(MultipartFile audio) {
        return callEnroll("/voice/enroll", audio, "voice");
    }

    public BiometricVerifyResult verifyFace(MultipartFile image, String storedEmbeddingJson) {
        return callVerify("/face/verify", image, storedEmbeddingJson, "face");
    }

    public LivenessVerifyResult verifyFaceLiveness(
            MultipartFile frame1,
            MultipartFile frame2,
            String storedEmbeddingJson,
            String expectedDirection
    ) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file1", toByteArrayResource(frame1, "face1.jpg"));
        form.add("file2", toByteArrayResource(frame2, "face2.jpg"));
        form.add("stored_embedding", storedEmbeddingJson);
        form.add("expected_direction", expectedDirection == null ? "ANY" : expectedDirection);

        try {
            LivenessVerifyResult result = restClient.post()
                    .uri("/face/verify-liveness")
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve()
                    .body(LivenessVerifyResult.class);

            if (result == null) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AI service returned empty liveness verification");
            }
            return result;
        } catch (RestClientResponseException ex) {
            throw mapAiError(ex, "face liveness verification");
        } catch (ResourceAccessException ex) {
            throw mapUnreachableError("face liveness verification");
        } catch (RestClientException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "AI face liveness verification failed: " + ex.getMessage());
        }
    }

    public BiometricVerifyResult verifyVoice(MultipartFile audio, String storedEmbeddingJson) {
        return callVerify("/voice/verify", audio, storedEmbeddingJson, "voice");
    }

    private List<Double> callEnroll(String uri, MultipartFile file, String modality) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", toByteArrayResource(file, modality + ".bin"));

        try {
            Map<String, Object> response = restClient.post()
                    .uri(uri)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve()
                    .body(MAP_TYPE);

            if (response == null || !response.containsKey("embedding")) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AI service returned empty " + modality + " embedding");
            }
            return objectMapper.convertValue(
                    response.get("embedding"),
                    objectMapper.getTypeFactory().constructCollectionType(List.class, Double.class)
            );
        } catch (RestClientResponseException ex) {
            throw mapAiError(ex, modality + " enrollment");
        } catch (ResourceAccessException ex) {
            throw mapUnreachableError(modality + " enrollment");
        } catch (RestClientException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "AI " + modality + " enrollment failed: " + ex.getMessage());
        }
    }

    private BiometricVerifyResult callVerify(
            String uri,
            MultipartFile file,
            String storedEmbeddingJson,
            String modality
    ) {
        MultiValueMap<String, Object> form = new LinkedMultiValueMap<>();
        form.add("file", toByteArrayResource(file, modality + ".bin"));
        form.add("stored_embedding", storedEmbeddingJson);

        try {
            BiometricVerifyResult result = restClient.post()
                    .uri(uri)
                    .contentType(MediaType.MULTIPART_FORM_DATA)
                    .body(form)
                    .retrieve()
                    .body(BiometricVerifyResult.class);

            if (result == null) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "AI service returned empty " + modality + " verification");
            }
            return result;
        } catch (RestClientResponseException ex) {
            throw mapAiError(ex, modality + " verification");
        } catch (ResourceAccessException ex) {
            throw mapUnreachableError(modality + " verification");
        } catch (RestClientException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY,
                    "AI " + modality + " verification failed: " + ex.getMessage());
        }
    }

    private ByteArrayResource toByteArrayResource(MultipartFile file, String fallbackName) {
        try {
            byte[] bytes = file.getBytes();
            String filename = (file.getOriginalFilename() == null || file.getOriginalFilename().isBlank())
                    ? fallbackName
                    : file.getOriginalFilename();
            return new ByteArrayResource(bytes) {
                @Override
                public String getFilename() {
                    return filename;
                }
            };
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Could not read uploaded file: " + ex.getMessage());
        }
    }

    private ApiException mapUnreachableError(String action) {
        return new ApiException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "AI service is not reachable at " + baseUrl + " during " + action
                        + ". Make sure FastAPI (ai-service) is running on port 8000."
        );
    }

    private ApiException mapAiError(RestClientResponseException ex, String action) {
        String detail = ex.getResponseBodyAsString();
        try {
            JsonNode node = objectMapper.readTree(detail);
            if (node.has("detail")) {
                detail = node.get("detail").asText();
            }
        } catch (JsonProcessingException ignored) {
            // Keep raw body text if not JSON
        }
        HttpStatus status = ex.getStatusCode().is4xxClientError()
                ? HttpStatus.BAD_REQUEST
                : HttpStatus.BAD_GATEWAY;
        return new ApiException(status, "AI " + action + " failed: " + detail);
    }
}
