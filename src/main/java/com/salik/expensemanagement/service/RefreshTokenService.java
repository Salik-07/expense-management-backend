package com.salik.expensemanagement.service;

import com.salik.expensemanagement.model.RefreshToken;
import com.salik.expensemanagement.repository.RefreshTokenRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Creates refresh tokens (and, in the next tasks, checks and revokes them).
 *
 * Access token (JWT): short-lived (1 hour in dev), sent on every request.
 * Refresh token:      long-lived (7 days in dev), only sent to /api/auth/refresh to get a new access
 *                     token, so the user doesn't have to type their password every hour.
 */
@Slf4j
@Service
public class RefreshTokenService {

    /** Cryptographically secure random numbers: the token must be impossible to guess. */
    private static final SecureRandom RANDOM = new SecureRandom();

    private final RefreshTokenRepository refreshTokenRepository;
    private final long expirationSeconds;

    public RefreshTokenService(RefreshTokenRepository refreshTokenRepository,
                               @Value("${app.jwt.refresh-expiration-seconds}") long expirationSeconds) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.expirationSeconds = expirationSeconds;
    }

    /**
     * Creates a new refresh token for a user and returns the raw token for the client.
     * Only its hash is saved; the raw value exists only in this response.
     */
    public String create(String userId) {
        byte[] bytes = new byte[32]; // 256 random bits
        RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); // URL-safe text

        Instant now = Instant.now();
        refreshTokenRepository.save(new RefreshToken(
                null, hash(rawToken), userId, now.plusSeconds(expirationSeconds), false, now));
        log.debug("Refresh token issued. userId={}", userId); // never the token
        return rawToken;
    }

    /**
     * SHA-256 of the token, as hex text. Unlike BCrypt, the same input always gives the same hash,
     * so the token can be looked up by it. That's safe here because the token is long and random,
     * not a password a person picked.
     */
    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e); // every Java has it
        }
    }
}
