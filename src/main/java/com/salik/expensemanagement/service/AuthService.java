package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.LoginRequest;
import com.salik.expensemanagement.dto.response.LoginResponse;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.security.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

/**
 * Login: checks the email + password and hands out a JWT.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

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
}
