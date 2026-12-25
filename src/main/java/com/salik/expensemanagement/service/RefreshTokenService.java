package com.salik.expensemanagement.service;

import com.salik.expensemanagement.exception.InvalidRefreshTokenException;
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
 * Creates refresh tokens, checks and uses them up (refresh), and revokes them (logout).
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
     * Uses up a refresh token: checks it and stamps it as used, so it works only once (rotation).
     * Returns the id of the user it belongs to; the caller then issues a new token pair.
     *
     * Throws InvalidRefreshTokenException (→ 401) if the token is unknown, expired or already used.
     *
     * Think of the refresh token as a one-time coupon. consume() is the cashier who checks it
     * before giving you a new pair of tokens.
     *
     * 1. Find the coupon. We only stored the hash, so we hash what you sent and look for it.
     *    If it's not there, it's fake: 401.
     * 2. Already used? If it's marked revoked, someone is using it a second time. That could be
     *    a thief with a copied token, so we log a warning and refuse it: 401.
     * 3. Expired? If its date has passed, refuse it: 401. MongoDB deletes expired tokens by
     *    itself, but only about once a minute, so this check covers that short gap.
     * 4. Stamp it as used, safely (see the comment above step 4 in the code).
     * 5. All good? Return the user's id, so AuthService can issue a new access token and a new
     *    refresh token.
     */
    public String consume(String rawToken) {
        String tokenHash = hash(rawToken);
        RefreshToken token = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(InvalidRefreshTokenException::new);

        if (token.isRevoked()) {
            // Someone sent a token that was already used or logged out: possibly a stolen copy
            log.warn("Revoked refresh token was reused. userId={}", token.getUserId());
            throw new InvalidRefreshTokenException();
        }
        if (token.getExpiresAt().isBefore(Instant.now())) {
            // Expired, but MongoDB's TTL clean-up (about once a minute) hasn't deleted it yet
            throw new InvalidRefreshTokenException();
        }
        /*
         * Step 4: stamp it as used. This is for two requests carrying the same token that
         * arrive at exactly the same moment.
         *
         * Without step 4:
         *
         *   Time | Request A                          | Request B
         *   -----+------------------------------------+------------------------------------
         *   1    | Finds the token, revoked = false   | Finds the token, revoked = false
         *   2    | Step 2: "not used", OK             | Step 2: "not used", OK
         *   3    | Gets new tokens                    | Also gets new tokens
         *
         * Both read the token before either one marked it used, so both pass step 2. One coupon
         * was used twice. That's a bug: a thief and the real user could both get in.
         *
         * With step 4, both requests send MongoDB this one command:
         *   "Set revoked = true, but only where revoked is still false."
         * MongoDB runs the two commands one after the other, never both at once:
         * - A's command runs first. It finds revoked = false, changes it to true, and replies
         *   "1 changed". A wins.
         * - B's command runs next. It finds revoked = true already, so nothing matches. MongoDB
         *   replies "0 changed". B gets 401.
         *
         * Real-world example: two people grab the same last concert ticket at once. Both saw
         * "available" on screen. But the box office stamps tickets one at a time, so the first
         * stamp wins and the second person is told "already sold".
         */
        if (refreshTokenRepository.revokeIfActive(tokenHash) == 0) {
            // Another request used this same token a moment ago and won
            log.warn("Refresh token used twice at the same time. userId={}", token.getUserId());
            throw new InvalidRefreshTokenException();
        }
        return token.getUserId();
    }

    /**
     * Logout: stamps the user's refresh token as revoked, so it can't be swapped for new tokens.
     *
     * Only the user's own token is revoked. An unknown token, or another user's, is ignored:
     * logout still succeeds, because there is nothing useful to tell the client.
     */
    public void revoke(String rawToken, String userId) {
        String tokenHash = hash(rawToken);
        boolean ownToken = refreshTokenRepository.findByTokenHash(tokenHash)
                .filter(token -> token.getUserId().equals(userId))
                .isPresent();

        if (ownToken) {
            refreshTokenRepository.revokeIfActive(tokenHash); // already revoked → nothing changes
        } else {
            log.warn("Logout with an unknown refresh token or another user's. userId={}", userId);
        }
    }

    /**
     * Revokes all of a user's refresh tokens, e.g. when an admin deactivates them.
     * Returns how many were revoked. Their access tokens are handled by JwtAuthenticationFilter,
     * which refuses a deactivated user on every request.
     */
    public long revokeAllForUser(String userId) {
        return refreshTokenRepository.revokeAllActiveByUserId(userId);
    }

    /** Deletes all of a user's refresh tokens, when the user is deleted. Returns how many were deleted. */
    public long deleteAllForUser(String userId) {
        return refreshTokenRepository.deleteByUserId(userId);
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
