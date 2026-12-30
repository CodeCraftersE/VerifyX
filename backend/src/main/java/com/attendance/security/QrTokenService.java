package com.attendance.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.Base64;
import java.util.Date;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class QrTokenService {

    public static final long QR_TOKEN_TTL_SECONDS = 35L;
    public static final long QR_TOKEN_TTL_MS = QR_TOKEN_TTL_SECONDS * 1000L;

    public static final long VERIFICATION_TOKEN_TTL_SECONDS = 120L;
    public static final long VERIFICATION_TOKEN_TTL_MS = VERIFICATION_TOKEN_TTL_SECONDS * 1000L;

    private static final String HMAC_ALGO = "HmacSHA256";
    private static final long MAX_FUTURE_SKEW_MS = 2_000L;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SecretKey verificationSigningKey;
    private final Clock clock;

    @Autowired
    public QrTokenService(@Value("${app.jwt.secret}") String base64Secret) {
        this(base64Secret, Clock.systemUTC());
    }

    public QrTokenService(String base64Secret, Clock clock) {
        this.verificationSigningKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Secret));
        this.clock = clock;
    }

    public record ParsedQrToken(Long sessionId, long timestampMs, String signature) {
    }

    /**
     * Generates a short-lived signed QR token: sessionId.timestampMs.hmacSignature
     */
    public String generateQrToken(Long sessionId, String qrSecretKey) {
        long timestampMs = clock.millis();
        return generateQrToken(sessionId, qrSecretKey, timestampMs);
    }

    public String generateQrToken(Long sessionId, String qrSecretKey, long timestampMs) {
        String payload = sessionId + "." + timestampMs;
        String signature = sign(payload, qrSecretKey);
        return payload + "." + signature;
    }

    /**
     * Parses the raw qrToken string into sessionId, timestampMs, and signature.
     */
    public ParsedQrToken parseQrToken(String qrToken) {
        if (qrToken == null || qrToken.isBlank()) {
            throw new IllegalArgumentException("QR token is missing");
        }
        String[] parts = qrToken.trim().split("\\.");
        if (parts.length != 3) {
            throw new IllegalArgumentException("Malformed QR token");
        }
        try {
            Long sessionId = Long.parseLong(parts[0]);
            long timestampMs = Long.parseLong(parts[1]);
            if (parts[2].isBlank()) {
                throw new IllegalArgumentException("Missing QR token signature");
            }
            return new ParsedQrToken(sessionId, timestampMs, parts[2]);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Malformed QR token payload");
        }
    }

    /**
     * Verifies both the HMAC-SHA256 signature and the 15-second expiration window.
     */
    public boolean isQrTokenValid(ParsedQrToken parsed, String qrSecretKey) {
        String payload = parsed.sessionId() + "." + parsed.timestampMs();
        String expectedSig = sign(payload, qrSecretKey);

        byte[] expectedBytes = expectedSig.getBytes(StandardCharsets.UTF_8);
        byte[] actualBytes = parsed.signature().getBytes(StandardCharsets.UTF_8);
        if (!MessageDigest.isEqual(expectedBytes, actualBytes)) {
            return false;
        }

        long ageMs = clock.millis() - parsed.timestampMs();
        return ageMs >= -MAX_FUTURE_SKEW_MS && ageMs <= QR_TOKEN_TTL_MS;
    }

    /**
     * Generates a random 4-digit spoken passphrase formatted as "7 - 2 - 9 - 4"
     * to defeat pre-recorded voice replay attacks.
     */
    public String generatePassphrase() {
        int d1 = SECURE_RANDOM.nextInt(10);
        int d2 = SECURE_RANDOM.nextInt(10);
        int d3 = SECURE_RANDOM.nextInt(10);
        int d4 = SECURE_RANDOM.nextInt(10);
        return d1 + " - " + d2 + " - " + d3 + " - " + d4;
    }

    /**
     * Generates a random directional head-turn challenge ("LEFT" or "RIGHT").
     */
    public String generateLivenessDirection() {
        return SECURE_RANDOM.nextBoolean() ? "LEFT" : "RIGHT";
    }

    /**
     * Issues a temporary 2-minute JWT verificationToken (without a role claim so it
     * cannot be reused as a full login token) authorizing the student to proceed to
     * face + voice verification.
     */
    public String generateVerificationToken(
            String studentEmail,
            Long studentId,
            Long sessionId,
            double distanceMeters
    ) {
        return generateVerificationToken(
                studentEmail,
                studentId,
                sessionId,
                distanceMeters,
                generatePassphrase(),
                generateLivenessDirection()
        );
    }

    public String generateVerificationToken(
            String studentEmail,
            Long studentId,
            Long sessionId,
            double distanceMeters,
            String passphrase
    ) {
        return generateVerificationToken(
                studentEmail,
                studentId,
                sessionId,
                distanceMeters,
                passphrase,
                generateLivenessDirection()
        );
    }

    public String generateVerificationToken(
            String studentEmail,
            Long studentId,
            Long sessionId,
            double distanceMeters,
            String passphrase,
            String livenessDirection
    ) {
        long nowMs = clock.millis();
        Date now = new Date(nowMs);
        Date expiry = new Date(nowMs + VERIFICATION_TOKEN_TTL_MS);

        return Jwts.builder()
                .subject(studentEmail)
                .claim("type", "VERIFICATION")
                .claim("studentId", studentId)
                .claim("sessionId", sessionId)
                .claim("distanceMeters", distanceMeters)
                .claim("passphrase", passphrase)
                .claim("livenessDirection", livenessDirection)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(verificationSigningKey)
                .compact();
    }

    public Claims parseVerificationToken(String token) {
        return Jwts.parser()
                .verifyWith(verificationSigningKey)
                .clock(() -> Date.from(clock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private String sign(String payload, String secretKey) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGO);
            SecretKeySpec keySpec = new SecretKeySpec(
                    secretKey.getBytes(StandardCharsets.UTF_8),
                    HMAC_ALGO
            );
            mac.init(keySpec);
            byte[] rawHmac = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(rawHmac);
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("Failed to sign QR token", ex);
        }
    }
}
