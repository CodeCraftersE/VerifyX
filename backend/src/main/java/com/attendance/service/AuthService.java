package com.attendance.service;

import com.attendance.dto.AuthResponse;
import com.attendance.dto.LoginRequest;
import com.attendance.dto.RegisterRequest;
import com.attendance.entity.Role;
import com.attendance.entity.User;
import com.attendance.exception.ApiException;
import com.attendance.repository.UserRepository;
import com.attendance.security.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final String allowedAdminEmail;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuthenticationManager authenticationManager,
            @Value("${app.admin.email:admin@gmail.com}") String allowedAdminEmail
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
        this.allowedAdminEmail = allowedAdminEmail.trim().toLowerCase();
    }

    public AuthResponse register(RegisterRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();

        if (request.role() == Role.ADMIN) {
            if (!normalizedEmail.equals(allowedAdminEmail)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "Admin registration is restricted to the designated admin Gmail account."
                );
            }
            if (userRepository.existsByRole(Role.ADMIN)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "An admin account already exists. Secondary admins are not allowed."
                );
            }
        }

        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ApiException(HttpStatus.CONFLICT, "Email is already registered");
        }

        String deviceId = normalizeDeviceId(request.deviceId());
        if (request.role() == Role.STUDENT && deviceId != null) {
            userRepository.findByRegisteredDeviceId(deviceId).ifPresent(other -> {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "This device is already registered to another student account. Ask Admin to reset device binding."
                );
            });
        }

        User user = new User(
                request.name().trim(),
                normalizedEmail,
                passwordEncoder.encode(request.password()),
                request.role(),
                request.faceEmbedding(),
                request.voiceEmbedding()
        );
        if (request.role() == Role.STUDENT && deviceId != null) {
            user.setRegisteredDeviceId(deviceId);
        }

        User saved = userRepository.save(user);
        String token = jwtService.generateToken(saved);
        return new AuthResponse(token, saved.getId(), saved.getName(), saved.getEmail(), saved.getRole());
    }

    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase();
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedEmail, request.password())
        );

        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "Invalid email or password"));

        if (user.getRole() == Role.ADMIN && !normalizedEmail.equals(allowedAdminEmail)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN,
                    "Admin access is restricted to the single designated admin Gmail account."
            );
        }

        // Device binding check for STUDENT accounts (prevents one phone marking for multiple friends)
        String deviceId = normalizeDeviceId(request.deviceId());
        if (user.getRole() == Role.STUDENT && deviceId != null) {
            if (user.getRegisteredDeviceId() == null || user.getRegisteredDeviceId().isBlank()) {
                userRepository.findByRegisteredDeviceId(deviceId).ifPresent(other -> {
                    if (!other.getId().equals(user.getId())) {
                        throw new ApiException(
                                HttpStatus.FORBIDDEN,
                                "This device is already bound to another student account. Ask Admin to reset device binding."
                        );
                    }
                });
                user.setRegisteredDeviceId(deviceId);
                userRepository.save(user);
            } else if (!user.getRegisteredDeviceId().equals(deviceId)) {
                throw new ApiException(
                        HttpStatus.FORBIDDEN,
                        "This student account is locked to a different device. Ask Admin to reset device binding."
                );
            }
        }

        String token = jwtService.generateToken(user);
        return new AuthResponse(token, user.getId(), user.getName(), user.getEmail(), user.getRole());
    }

    private String normalizeDeviceId(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        return trimmed.length() > 128 ? trimmed.substring(0, 128) : trimmed;
    }
}
