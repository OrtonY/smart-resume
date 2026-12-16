package com.smartresume.common.security;

import com.smartresume.common.exception.AppException;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class AuthTokenService {

    private static final String HMAC_SHA_256 = "HmacSHA256";

    private final JsonMapper objectMapper;
    private final AuthTokenProperties properties;

    public AuthTokenService(JsonMapper objectMapper, AuthTokenProperties properties) {
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    public String createToken(long userId, long credentialVersion) {
        Instant now = Instant.now();
        TokenPayload payload = new TokenPayload(
            now.getEpochSecond(),
            now.plusSeconds(Duration.ofDays(properties.tokenValidityDays()).getSeconds()).getEpochSecond(),
            userId,
            credentialVersion,
            UUID.randomUUID().toString()
        );
        String encodedPayload = encodePayload(payload);
        return encodedPayload + "." + sign(encodedPayload);
    }

    public TokenPayload verifyToken(String token) {
        if (token == null || token.isBlank()) {
            throw AppException.of(HttpStatus.UNAUTHORIZED, "error.auth.tokenMissing");
        }

        String[] segments = token.split("\\.");
        if (segments.length != 2) {
            throw AppException.of(HttpStatus.UNAUTHORIZED, "error.auth.tokenInvalid");
        }

        String payload = segments[0];
        String expectedSignature = sign(payload);
        if (!expectedSignature.equals(segments[1])) {
            throw AppException.of(HttpStatus.UNAUTHORIZED, "error.auth.tokenSignatureInvalid");
        }

        try {
            String json = new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8);
            TokenPayload tokenPayload = objectMapper.readValue(json, TokenPayload.class);
            if (tokenPayload.expiresAtEpochSecond() < Instant.now().getEpochSecond()) {
                throw AppException.of(HttpStatus.UNAUTHORIZED, "error.auth.tokenExpired");
            }
            return tokenPayload;
        } catch (JacksonException | IllegalArgumentException exception) {
            throw AppException.of(HttpStatus.UNAUTHORIZED, "error.auth.tokenUndecodable");
        }
    }

    private String encodePayload(TokenPayload payload) {
        try {
            String json = objectMapper.writeValueAsString(payload);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
        } catch (JacksonException exception) {
            throw new IllegalStateException("Unable to serialize access token payload", exception);
        }
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_SHA_256);
            mac.init(new SecretKeySpec(properties.tokenSecret().getBytes(StandardCharsets.UTF_8), HMAC_SHA_256));
            byte[] signature = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(signature);
        } catch (NoSuchAlgorithmException | InvalidKeyException exception) {
            throw new IllegalStateException("Unable to sign access token", exception);
        }
    }

    public record TokenPayload(
        long issuedAtEpochSecond,
        long expiresAtEpochSecond,
        long userId,
        long credentialVersion,
        String nonce
    ) {
    }
}
