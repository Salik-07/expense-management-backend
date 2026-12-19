package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.LoginRequest;
import com.salik.expensemanagement.dto.request.RefreshRequest;
import com.salik.expensemanagement.dto.response.LoginResponse;
import com.salik.expensemanagement.exception.InvalidRefreshTokenException;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.UserRepository;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.security.JwtService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for AuthService (login, refresh, logout): everything it calls is a mock.
 */
@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private JwtService jwtService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private RevokedTokenService revokedTokenService;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(
                authenticationManager, jwtService, refreshTokenService, userRepository, revokedTokenService);
    }

    @Test
    void login_validCredentials_returnsBearerTokenForThatUser() {
        CustomUserDetails ali = new CustomUserDetails(new User(
                "u1", "Ali Khan", "ali@example.com", "$2a$10$hash", Role.EMPLOYEE, true, Instant.now()));
        Authentication success = UsernamePasswordAuthenticationToken.authenticated(ali, null, ali.getAuthorities());
        when(authenticationManager.authenticate(any())).thenReturn(success);
        when(jwtService.generateToken("u1", "ali@example.com", Role.EMPLOYEE)).thenReturn("signed.jwt.token");
        when(jwtService.getExpirationSeconds()).thenReturn(3600L);
        when(refreshTokenService.create("u1")).thenReturn("raw-refresh-token");

        LoginResponse response = authService.login(new LoginRequest("ali@example.com", "password123"));

        assertThat(response.token()).isEqualTo("signed.jwt.token");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(3600);
        assertThat(response.refreshToken()).isEqualTo("raw-refresh-token");

        // The typed email and password were handed to Spring Security to check
        ArgumentCaptor<Authentication> attempt = ArgumentCaptor.forClass(Authentication.class);
        verify(authenticationManager).authenticate(attempt.capture());
        assertThat(attempt.getValue().getName()).isEqualTo("ali@example.com");
        assertThat(attempt.getValue().getCredentials()).isEqualTo("password123");
    }

    @Test
    void login_badCredentials_throwsAndIssuesNoToken() {
        when(authenticationManager.authenticate(any())).thenThrow(new BadCredentialsException("Bad credentials"));

        assertThatThrownBy(() -> authService.login(new LoginRequest("ali@example.com", "wrong-pass")))
                .isInstanceOf(BadCredentialsException.class);

        verifyNoInteractions(jwtService, refreshTokenService); // no tokens for a failed login
    }

    @Test
    void refresh_validToken_returnsNewPairWithTheUsersCurrentRole() {
        when(refreshTokenService.consume("old-refresh")).thenReturn("u1");
        // Loaded fresh from the database: Ali has been promoted to MANAGER since he logged in
        when(userRepository.findById("u1")).thenReturn(Optional.of(new User(
                "u1", "Ali Khan", "ali@example.com", "$2a$10$hash", Role.MANAGER, true, Instant.now())));
        when(jwtService.generateToken("u1", "ali@example.com", Role.MANAGER)).thenReturn("new.jwt.token");
        when(jwtService.getExpirationSeconds()).thenReturn(3600L);
        when(refreshTokenService.create("u1")).thenReturn("new-refresh");

        LoginResponse response = authService.refresh(new RefreshRequest("old-refresh"));

        assertThat(response.token()).isEqualTo("new.jwt.token");
        assertThat(response.refreshToken()).isEqualTo("new-refresh");
        assertThat(response.expiresIn()).isEqualTo(3600);
    }

    @Test
    void refresh_revokedOrUnknownToken_throwsAndIssuesNoTokens() {
        when(refreshTokenService.consume("used-refresh")).thenThrow(new InvalidRefreshTokenException());

        assertThatThrownBy(() -> authService.refresh(new RefreshRequest("used-refresh")))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verifyNoInteractions(jwtService, userRepository);
    }

    @Test
    void refresh_deactivatedUser_throwsAndIssuesNoTokens() {
        when(refreshTokenService.consume("old-refresh")).thenReturn("u1");
        when(userRepository.findById("u1")).thenReturn(Optional.of(new User(
                "u1", "Ali Khan", "ali@example.com", "$2a$10$hash", Role.EMPLOYEE, false, Instant.now())));

        assertThatThrownBy(() -> authService.refresh(new RefreshRequest("old-refresh")))
                .isInstanceOf(InvalidRefreshTokenException.class);

        verifyNoInteractions(jwtService);
    }

    @Test
    void logout_blocksTheAccessTokenAndRevokesTheRefreshToken() {
        authService.logout("u1", "access.jwt.token", "raw-refresh-token");

        verify(revokedTokenService).revoke("access.jwt.token", "u1");
        verify(refreshTokenService).revoke("raw-refresh-token", "u1");
    }
}
