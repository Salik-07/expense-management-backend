package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.LoginRequest;
import com.salik.expensemanagement.dto.request.RefreshRequest;
import com.salik.expensemanagement.dto.response.LoginResponse;
import com.salik.expensemanagement.exception.InvalidRefreshTokenException;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.UserRepository;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.security.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

/**
 * Login, refresh and logout: hands out tokens and takes them back.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final UserRepository userRepository;
    private final RevokedTokenService revokedTokenService;

    /**
     * 1. The AuthenticationManager checks the email, the password and the active flag.
     *    If anything is wrong it throws an AuthenticationException, which GlobalExceptionHandler
     *    turns into 401 "Invalid email or password" (the same message for every case, D13).
     * 2. On success it returns the logged-in user (our CustomUserDetails).
     * 3. We create a token holding that user's email, id and role, plus a refresh token (D16).
     */
    public LoginResponse login(LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(request.email(), request.password()));

        CustomUserDetails user = (CustomUserDetails) authentication.getPrincipal();
        String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getRole());
        String refreshToken = refreshTokenService.create(user.getId());

        log.info("User logged in. userId={}, role={}", user.getId(), user.getRole()); // never the token
        return LoginResponse.bearer(token, jwtService.getExpirationSeconds(), refreshToken);
    }

    /**
     * Swaps a refresh token for a new access token + refresh token (rotation, D16).
     *
     * 1. RefreshTokenService uses up the old refresh token, so it can't be used again.
     * 2. The user is loaded fresh from MongoDB: a deleted or deactivated user gets no new tokens,
     *    and a changed role goes into the new access token.
     * 3. A new pair is issued, exactly like at login.
     *
     * Any problem → InvalidRefreshTokenException → 401; the client should send the user to log in.
     */
    public LoginResponse refresh(RefreshRequest request) {
        String userId = refreshTokenService.consume(request.refreshToken());

        User user = userRepository.findById(userId)
                .filter(User::isActive)
                .orElseThrow(InvalidRefreshTokenException::new);

        String token = jwtService.generateToken(user.getId(), user.getEmail(), user.getRole());
        String refreshToken = refreshTokenService.create(user.getId());

        log.info("Token refreshed. userId={}", user.getId());
        return LoginResponse.bearer(token, jwtService.getExpirationSeconds(), refreshToken);
    }

    /**
     * Logout (D16): ends this login, on this device only.
     *
     * 1. The access token is put on the blocked list until it expires.
     * 2. The refresh token is revoked, so it can't be swapped for new tokens.
     *
     * The user's other logins (another phone or browser) have their own tokens and keep working.
     */
    public void logout(String userId, String accessToken, String refreshToken) {
        revokedTokenService.revoke(accessToken, userId);
        refreshTokenService.revoke(refreshToken, userId);
        log.info("User logged out. userId={}", userId);
    }
}
