package com.attendance.service;

import com.attendance.client.AiServiceClient;
import com.attendance.dto.BiometricStatusResponse;
import com.attendance.dto.BiometricStatusResponse.BiometricRequestRow;
import com.attendance.dto.EnrollmentResponse;
import com.attendance.entity.BiometricUpdateRequest;
import com.attendance.entity.User;
import com.attendance.exception.ApiException;
import com.attendance.repository.BiometricUpdateRequestRepository;
import com.attendance.repository.UserRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class EnrollmentService {

    private final UserRepository userRepository;
    private final BiometricUpdateRequestRepository updateRequestRepository;
    private final AiServiceClient aiServiceClient;
    private final BiometricMediaStorage mediaStorage;
    private final ObjectMapper objectMapper;

    public EnrollmentService(
            UserRepository userRepository,
            BiometricUpdateRequestRepository updateRequestRepository,
            AiServiceClient aiServiceClient,
            BiometricMediaStorage mediaStorage,
            ObjectMapper objectMapper
    ) {
        this.userRepository = userRepository;
        this.updateRequestRepository = updateRequestRepository;
        this.aiServiceClient = aiServiceClient;
        this.mediaStorage = mediaStorage;
        this.objectMapper = objectMapper;
    }

    public BiometricStatusResponse getEnrollmentStatus(String email) {
        User user = getUserOrThrow(email);
        boolean faceEnrolled = user.getFaceEmbedding() != null && !user.getFaceEmbedding().isBlank();
        boolean voiceEnrolled = user.getVoiceEmbedding() != null && !user.getVoiceEmbedding().isBlank();

        List<BiometricRequestRow> requests = updateRequestRepository
                .findByStudentIdOrderByRequestedAtDesc(user.getId())
                .stream()
                .map(r -> {
                    boolean hasOld = "FACE".equalsIgnoreCase(r.getModality())
                            ? user.getFaceMediaPath() != null && !user.getFaceMediaPath().isBlank()
                            : user.getVoiceMediaPath() != null && !user.getVoiceMediaPath().isBlank();
                    boolean hasNew = r.getRequestedMediaPath() != null && !r.getRequestedMediaPath().isBlank();
                    return new BiometricRequestRow(
                            r.getId(),
                            user.getId(),
                            user.getName(),
                            user.getEmail(),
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
                })
                .toList();

        return new BiometricStatusResponse(faceEnrolled, voiceEnrolled, requests);
    }

    public EnrollmentResponse enrollFace(String email, MultipartFile image) {
        return enrollFace(email, image, null);
    }

    public EnrollmentResponse enrollFace(String email, MultipartFile image, String reason) {
        User user = getUserOrThrow(email);
        List<Double> newEmbedding = aiServiceClient.enrollFace(image);
        String newJson = toJson(newEmbedding);

        if (user.getFaceEmbedding() == null || user.getFaceEmbedding().isBlank()) {
            user.setFaceEmbedding(newJson);
            user.setFaceMediaPath(mediaStorage.saveCurrent(user.getId(), "FACE", image));
            userRepository.save(user);
            return new EnrollmentResponse(
                    true,
                    "face",
                    newEmbedding.size(),
                    false,
                    "ENROLLED",
                    "Face enrolled successfully."
            );
        }

        // Already enrolled: keep previous embedding & photo untouched, save request + new preview photo for Admin review
        Double similarity = computeCosineSimilarity(newEmbedding, user.getFaceEmbedding());
        String cleanReason = (reason == null || reason.isBlank())
                ? "Student requested face update"
                : reason.trim();
        BiometricUpdateRequest req = updateRequestRepository.save(new BiometricUpdateRequest(
                user.getId(),
                "FACE",
                newJson,
                similarity,
                cleanReason
        ));
        req.setRequestedMediaPath(mediaStorage.saveRequest(req.getId(), "FACE", image));
        updateRequestRepository.save(req);

        return new EnrollmentResponse(
                false,
                "face",
                newEmbedding.size(),
                true,
                "PENDING_APPROVAL",
                "Face update submitted for admin approval. Your previous face remains active until approved."
        );
    }

    public EnrollmentResponse enrollVoice(String email, MultipartFile audio) {
        return enrollVoice(email, audio, null);
    }

    public EnrollmentResponse enrollVoice(String email, MultipartFile audio, String reason) {
        User user = getUserOrThrow(email);
        List<Double> newEmbedding = aiServiceClient.enrollVoice(audio);
        String newJson = toJson(newEmbedding);

        if (user.getVoiceEmbedding() == null || user.getVoiceEmbedding().isBlank()) {
            user.setVoiceEmbedding(newJson);
            user.setVoiceMediaPath(mediaStorage.saveCurrent(user.getId(), "VOICE", audio));
            userRepository.save(user);
            return new EnrollmentResponse(
                    true,
                    "voice",
                    newEmbedding.size(),
                    false,
                    "ENROLLED",
                    "Voice enrolled successfully."
            );
        }

        // Already enrolled: keep previous embedding & voice untouched, save request + new voice clip for Admin review
        Double similarity = computeCosineSimilarity(newEmbedding, user.getVoiceEmbedding());
        String cleanReason = (reason == null || reason.isBlank())
                ? "Student requested voice update"
                : reason.trim();
        BiometricUpdateRequest req = updateRequestRepository.save(new BiometricUpdateRequest(
                user.getId(),
                "VOICE",
                newJson,
                similarity,
                cleanReason
        ));
        req.setRequestedMediaPath(mediaStorage.saveRequest(req.getId(), "VOICE", audio));
        updateRequestRepository.save(req);

        return new EnrollmentResponse(
                false,
                "voice",
                newEmbedding.size(),
                true,
                "PENDING_APPROVAL",
                "Voice update submitted for admin approval. Your previous voice remains active until approved."
        );
    }

    private Double computeCosineSimilarity(List<Double> vecA, String existingJson) {
        try {
            List<Double> vecB = objectMapper.readValue(existingJson, new TypeReference<>() {});
            if (vecA.size() != vecB.size() || vecA.isEmpty()) {
                return null;
            }
            double dot = 0.0;
            double normA = 0.0;
            double normB = 0.0;
            for (int i = 0; i < vecA.size(); i++) {
                double a = vecA.get(i);
                double b = vecB.get(i);
                dot += a * b;
                normA += a * a;
                normB += b * b;
            }
            if (normA == 0.0 || normB == 0.0) {
                return null;
            }
            return Math.round((dot / (Math.sqrt(normA) * Math.sqrt(normB))) * 10000.0) / 10000.0;
        } catch (Exception ex) {
            return null;
        }
    }

    private User getUserOrThrow(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "User account not found"));
    }

    private String toJson(List<Double> embedding) {
        try {
            return objectMapper.writeValueAsString(embedding);
        } catch (JsonProcessingException ex) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "Failed to serialize embedding JSON");
        }
    }
}
