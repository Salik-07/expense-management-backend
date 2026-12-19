package com.salik.expensemanagement.service;

import com.salik.expensemanagement.model.RevokedToken;
import com.salik.expensemanagement.repository.RevokedTokenRepository;
import com.salik.expensemanagement.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for RevokedTokenService: the repository and JwtService are mocks.
 */
@ExtendWith(MockitoExtension.class)
class RevokedTokenServiceTest {

    @Mock
    private RevokedTokenRepository revokedTokenRepository;

    @Mock
    private JwtService jwtService;

    private RevokedTokenService revokedTokenService;

    @BeforeEach
    void setUp() {
        revokedTokenService = new RevokedTokenService(revokedTokenRepository, jwtService);
    }

    @Test
    void revoke_savesTheTokenIdAndItsExpiryNotTheToken() {
        Instant expiresAt = Instant.parse("2026-12-20T10:00:00Z");
        when(jwtService.extractTokenId("access.jwt.token")).thenReturn("jti-1");
        when(jwtService.extractExpiration("access.jwt.token")).thenReturn(expiresAt);

        revokedTokenService.revoke("access.jwt.token", "u1");

        ArgumentCaptor<RevokedToken> saved = ArgumentCaptor.forClass(RevokedToken.class);
        verify(revokedTokenRepository).save(saved.capture());
        assertThat(saved.getValue().getJti()).isEqualTo("jti-1");
        assertThat(saved.getValue().getUserId()).isEqualTo("u1");
        assertThat(saved.getValue().getExpiresAt()).isEqualTo(expiresAt); // TTL deletes it when the token expires
    }

    @Test
    void isRevoked_answersWhetherTheIdIsOnTheList() {
        when(revokedTokenRepository.existsById("jti-1")).thenReturn(true);
        when(revokedTokenRepository.existsById("jti-2")).thenReturn(false);

        assertThat(revokedTokenService.isRevoked("jti-1")).isTrue();
        assertThat(revokedTokenService.isRevoked("jti-2")).isFalse();
    }
}
