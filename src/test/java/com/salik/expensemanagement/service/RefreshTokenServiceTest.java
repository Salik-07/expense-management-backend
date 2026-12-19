package com.salik.expensemanagement.service;

import com.salik.expensemanagement.model.RefreshToken;
import com.salik.expensemanagement.repository.RefreshTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for RefreshTokenService: the repository is a mock.
 */
@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final long LIFETIME_SECONDS = 604800; // 7 days

    @Mock
    private RefreshTokenRepository refreshTokenRepository;

    private RefreshTokenService refreshTokenService;

    @BeforeEach
    void setUp() {
        refreshTokenService = new RefreshTokenService(refreshTokenRepository, LIFETIME_SECONDS);
    }

    @Test
    void create_savesOnlyTheHashWithExpiryAndReturnsTheRawToken() {
        String raw = refreshTokenService.create("u1");

        ArgumentCaptor<RefreshToken> saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(refreshTokenRepository).save(saved.capture());
        RefreshToken stored = saved.getValue();

        assertThat(raw).hasSize(43);                                   // 32 random bytes as URL-safe Base64
        assertThat(stored.getTokenHash()).isEqualTo(RefreshTokenService.hash(raw));
        assertThat(stored.getTokenHash()).isNotEqualTo(raw);           // the raw token is never stored
        assertThat(stored.getUserId()).isEqualTo("u1");
        assertThat(stored.isRevoked()).isFalse();
        assertThat(stored.getExpiresAt())
                .isCloseTo(Instant.now().plus(Duration.ofDays(7)), within(Duration.ofSeconds(5)));
    }

    @Test
    void create_givesADifferentTokenEveryTime() {
        String first = refreshTokenService.create("u1");
        String second = refreshTokenService.create("u1");

        assertThat(first).isNotEqualTo(second);
        verify(refreshTokenRepository, times(2)).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void hash_isSha256HexAndAlwaysTheSameForTheSameToken() {
        assertThat(RefreshTokenService.hash("abc"))
                .isEqualTo("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad") // known SHA-256 of "abc"
                .isEqualTo(RefreshTokenService.hash("abc"));
    }
}
