package com.salik.expensemanagement.security;

import com.salik.expensemanagement.model.Role;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.WeakKeyException;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for JwtService with real keys (no mocks needed: it only does maths on strings).
 */
class JwtServiceTest {

    private static final String SECRET = base64("unit-test-secret-key-that-is-32-bytes+");
    private static final String OTHER_SECRET = base64("a-different-secret-key-also-32-bytes!!");

    private final JwtService jwtService = new JwtService(SECRET, 3600);

    @Test
    void generateToken_thenExtractEmail_returnsTheSameEmail() {
        String token = jwtService.generateToken("u1", "ali@example.com", Role.EMPLOYEE);

        assertThat(token.split("\\.")).hasSize(3); // header.payload.signature
        assertThat(jwtService.extractEmail(token)).isEqualTo("ali@example.com");
    }

    @Test
    void generateToken_payloadHoldsIdAndRoleButNoPassword() {
        String token = jwtService.generateToken("u1", "ali@example.com", Role.MANAGER);
        String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);

        assertThat(payload).contains("\"jti\":", "\"sub\":\"ali@example.com\"", "\"userId\":\"u1\"",
                "\"role\":\"MANAGER\"", "\"iat\":", "\"exp\":");
        assertThat(payload).doesNotContainIgnoringCase("password");
    }

    @Test
    void generateToken_eachTokenGetsItsOwnId() {
        // Same user, same second: the tokens must still differ, so logout can block exactly one of them
        String first = jwtService.generateToken("u1", "ali@example.com", Role.EMPLOYEE);
        String second = jwtService.generateToken("u1", "ali@example.com", Role.EMPLOYEE);

        assertThat(jti(first)).isNotBlank();
        assertThat(jti(first)).isNotEqualTo(jti(second));
    }

    @Test
    void extractEmail_tamperedPayload_isRejected() {
        String[] parts = jwtService.generateToken("u1", "ali@example.com", Role.EMPLOYEE).split("\\.");
        String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        String forgedPayload = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(payload.replace("EMPLOYEE", "ADMIN").getBytes(StandardCharsets.UTF_8));
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];

        assertThatThrownBy(() -> jwtService.extractEmail(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void extractEmail_tokenSignedWithAnotherKey_isRejected() {
        String foreign = new JwtService(OTHER_SECRET, 3600).generateToken("u1", "ali@example.com", Role.ADMIN);

        assertThatThrownBy(() -> jwtService.extractEmail(foreign)).isInstanceOf(JwtException.class);
    }

    @Test
    void extractEmail_expiredToken_isRejected() {
        // A negative lifetime makes a token that expired 10 seconds before it was created
        String expired = new JwtService(SECRET, -10).generateToken("u1", "ali@example.com", Role.EMPLOYEE);

        assertThatThrownBy(() -> jwtService.extractEmail(expired)).isInstanceOf(ExpiredJwtException.class);
    }

    @Test
    void constructor_secretShorterThan32Bytes_isRefused() {
        assertThatThrownBy(() -> new JwtService(base64("too-short"), 3600)).isInstanceOf(WeakKeyException.class);
    }

    /** Reads the "jti" claim straight from the token's payload. */
    private static String jti(String token) {
        String payload = new String(Base64.getUrlDecoder().decode(token.split("\\.")[1]), StandardCharsets.UTF_8);
        return payload.replaceAll(".*\"jti\":\"([^\"]+)\".*", "$1");
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
