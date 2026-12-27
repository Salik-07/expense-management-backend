package com.salik.expensemanagement.security;

import com.salik.expensemanagement.model.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

/**
 * Creates and reads JWTs (JSON Web Tokens).
 *
 * A JWT is three Base64 parts joined by dots: header.payload.signature
 *   - header:    which algorithm signed it (HS256)
 *   - payload:   the "claims": jti (token id), sub (email), userId, role, iat (issued at), exp (expires at)
 *   - signature: made with our secret key, proves nobody changed the header or payload
 *
 * The payload is only encoded, not encrypted: anyone can read it (try jwt.io).
 * So it holds ids and the role, never a password or other private data.
 */
@Service
public class JwtService {

    /** Start of the header value "Authorization: Bearer <token>". */
    public static final String BEARER_PREFIX = "Bearer ";

    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_ROLE = "role";

    private final SecretKey key;
    private final long expirationSeconds;

    /**
     * @param base64Secret      app.jwt.secret: a Base64 key of at least 256 bits (32 bytes).
     *                          jjwt refuses shorter keys with a WeakKeyException, so a weak secret fails at start-up.
     * @param expirationSeconds app.jwt.expiration-seconds: token lifetime, set per profile (dev 3600, test 300)
     */
    public JwtService(@Value("${app.jwt.secret}") String base64Secret,
                      @Value("${app.jwt.expiration-seconds}") long expirationSeconds) {
        this.key = Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Secret));
        this.expirationSeconds = expirationSeconds;
    }

    /** Creates a signed token for a user who has just logged in. */
    public String generateToken(String userId, String email, Role role) {
        Instant now = Instant.now();
        return Jwts.builder()
                // A random id, different for every token. Logout uses it to block just this one token
                // until it expires, without affecting the user's other logins.
                .id(UUID.randomUUID().toString())
                .subject(email)
                .claim(CLAIM_USER_ID, userId)
                .claim(CLAIM_ROLE, role.name())
                // jjwt only accepts the old java.util.Date here, so our Instant is converted at this one spot.
                // Inside the token both become plain UTC seconds, e.g. "exp": 1767225600.
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expirationSeconds)))
                .signWith(key) // jjwt picks the algorithm from the key size: 32 bytes → HS256, 48 → HS384, 64 → HS512
                .compact();
    }

    /**
     * Returns the email (subject) inside a token.
     * Throws JwtException if the token was changed, signed with another key, malformed, or expired.
     */
    public String extractEmail(String token) {
        return parse(token).getSubject();
    }

    /** Returns the token's unique id (jti); logout blocks the token by this id. Throws JwtException like extractEmail. */
    public String extractTokenId(String token) {
        return parse(token).getId();
    }

    /** Returns when the token expires (exp). Throws JwtException like extractEmail. */
    public Instant extractExpiration(String token) {
        return parse(token).getExpiration().toInstant();
    }

    /** Token lifetime in seconds; the login response returns it as "expiresIn". */
    public long getExpirationSeconds() {
        return expirationSeconds;
    }

    /** Checks the signature and the expiry, then returns the claims. Throws JwtException if either check fails. */
    private Claims parse(String token) throws JwtException {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
