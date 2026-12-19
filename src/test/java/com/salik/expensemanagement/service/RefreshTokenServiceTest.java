package com.salik.expensemanagement.service;

import com.salik.expensemanagement.exception.InvalidRefreshTokenException;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for RefreshTokenService: the repository is a mock.
 */
@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {

    private static final long LIFETIME_SECONDS = 604800; // 7 days
    private static final String RAW = "raw-refresh-token";
    private static final String HASH = RefreshTokenService.hash(RAW);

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

    // ---------- consume (refresh) ----------

    @Test
    void consume_activeToken_stampsItAsUsedAndReturnsTheUserId() {
        givenStored(token("u1", false, Instant.now().plusSeconds(60)));
        when(refreshTokenRepository.revokeIfActive(HASH)).thenReturn(1L); // we won the stamp

        assertThat(refreshTokenService.consume(RAW)).isEqualTo("u1");
        verify(refreshTokenRepository).revokeIfActive(HASH);
    }

    @Test
    void consume_unknownToken_throws() {
        when(refreshTokenRepository.findByTokenHash(HASH)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> refreshTokenService.consume(RAW))
                .isInstanceOf(InvalidRefreshTokenException.class);
    }

    @Test
    void consume_alreadyRevokedToken_throws() {
        // Reuse of a used (or logged-out) refresh token, e.g. a stolen copy → 401
        givenStored(token("u1", true, Instant.now().plusSeconds(60)));

        assertThatThrownBy(() -> refreshTokenService.consume(RAW))
                .isInstanceOf(InvalidRefreshTokenException.class);
        verify(refreshTokenRepository, never()).revokeIfActive(anyString());
    }

    @Test
    void consume_expiredToken_throws() {
        // Past expiresAt, but MongoDB's TTL clean-up hasn't deleted it yet
        givenStored(token("u1", false, Instant.now().minusSeconds(1)));

        assertThatThrownBy(() -> refreshTokenService.consume(RAW))
                .isInstanceOf(InvalidRefreshTokenException.class);
        verify(refreshTokenRepository, never()).revokeIfActive(anyString());
    }

    @Test
    void consume_anotherRequestStampedItFirst_throws() {
        // Both requests read revoked = false, but the other one's update won: MongoDB reports 0 changed
        givenStored(token("u1", false, Instant.now().plusSeconds(60)));
        when(refreshTokenRepository.revokeIfActive(HASH)).thenReturn(0L);

        assertThatThrownBy(() -> refreshTokenService.consume(RAW))
                .isInstanceOf(InvalidRefreshTokenException.class);
    }

    // ---------- revoke (logout) ----------

    @Test
    void revoke_ownToken_stampsIt() {
        givenStored(token("u1", false, Instant.now().plusSeconds(60)));

        refreshTokenService.revoke(RAW, "u1");

        verify(refreshTokenRepository).revokeIfActive(HASH);
    }

    @Test
    void revoke_anotherUsersToken_isLeftAlone() {
        givenStored(token("someone-else", false, Instant.now().plusSeconds(60)));

        refreshTokenService.revoke(RAW, "u1");

        verify(refreshTokenRepository, never()).revokeIfActive(anyString());
    }

    @Test
    void revoke_unknownToken_doesNothingAndDoesNotThrow() {
        when(refreshTokenRepository.findByTokenHash(HASH)).thenReturn(Optional.empty());

        refreshTokenService.revoke(RAW, "u1");

        verify(refreshTokenRepository, never()).revokeIfActive(anyString());
    }

    // ---------- helpers ----------

    /** A stored refresh token whose hash matches RAW. */
    private static RefreshToken token(String userId, boolean revoked, Instant expiresAt) {
        return new RefreshToken("t1", HASH, userId, expiresAt, revoked, Instant.now());
    }

    private void givenStored(RefreshToken token) {
        when(refreshTokenRepository.findByTokenHash(HASH)).thenReturn(Optional.of(token));
    }
}
