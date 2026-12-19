package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.request.LoginRequest;
import com.salik.expensemanagement.dto.request.RefreshRequest;
import com.salik.expensemanagement.dto.request.RegisterRequest;
import com.salik.expensemanagement.dto.response.LoginResponse;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.service.AuthService;
import com.salik.expensemanagement.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public endpoints for creating an account and logging in.
 *
 * Controllers stay thin: check the input (@Valid), call the service, choose the HTTP status.
 * Business rules live in the service; errors are turned into JSON by GlobalExceptionHandler.
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final UserService userService;
    private final AuthService authService;

    /**
     * POST /api/auth/register → 201 CREATED with the new user (no password).
     * Invalid fields → 400 (field map), email already used → 409.
     */
    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        UserResponse created = userService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * POST /api/auth/login → 200 OK with {token, tokenType, expiresIn}.
     * Missing or badly formatted fields → 400; wrong email, password or deactivated account → 401.
     */
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    /**
     * POST /api/auth/refresh → 200 OK with a new {token, tokenType, expiresIn, refreshToken}.
     * The refresh token sent in works only once. Missing token → 400; unknown, expired or
     * already-used token → 401.
     */
    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }
}
