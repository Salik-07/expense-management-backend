package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.request.LoginRequest;
import com.salik.expensemanagement.dto.request.RefreshRequest;
import com.salik.expensemanagement.dto.request.RegisterRequest;
import com.salik.expensemanagement.dto.response.LoginResponse;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.security.JwtService;
import com.salik.expensemanagement.service.AuthService;
import com.salik.expensemanagement.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Account and token endpoints: register, login, refresh (public) and logout (needs a token).
 *
 * Controllers stay thin: check the input (@Valid), call the service, choose the HTTP status.
 * Business rules live in the service; errors are turned into JSON by GlobalExceptionHandler.
 */
@Tag(name = "Auth", description = "Register, log in, refresh the token, log out")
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
    @Operation(summary = "Create an employee account")
    @SecurityRequirements // public: no token needed, so no lock icon in Swagger UI
    @PostMapping("/register")
    public ResponseEntity<UserResponse> register(@Valid @RequestBody RegisterRequest request) {
        UserResponse created = userService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * POST /api/auth/login → 200 OK with {token, tokenType, expiresIn, refreshToken}.
     * Missing or badly formatted fields → 400; wrong email, password or deactivated account → 401.
     */
    @Operation(summary = "Log in: returns an access token and a refresh token")
    @SecurityRequirements
    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    /**
     * POST /api/auth/refresh → 200 OK with a new {token, tokenType, expiresIn, refreshToken}.
     * The refresh token sent in works only once. Missing token → 400; unknown, expired or
     * already-used token → 401.
     */
    @Operation(summary = "Swap a refresh token for a new pair of tokens")
    @SecurityRequirements
    @PostMapping("/refresh")
    public ResponseEntity<LoginResponse> refresh(@Valid @RequestBody RefreshRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    /**
     * POST /api/auth/logout → 204 NO CONTENT. Needs a valid access token (the only non-public URL here).
     * Body: { "refreshToken": "..." } (same shape as refresh). Missing refresh token → 400.
     *
     * The @AuthenticationPrincipal parameter is the logged-in user that JwtAuthenticationFilter put in the
     * SecurityContext. The access token itself is read from the Authorization header, so it can be blocked.
     */
    @Operation(summary = "Log out: blocks this access token and revokes the refresh token")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@AuthenticationPrincipal CustomUserDetails user,
                                       // Hidden in Swagger UI: the page sends this header itself after "Authorize"
                                       @Parameter(hidden = true)
                                       @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
                                       @Valid @RequestBody RefreshRequest request) {
        // Safe: this URL is only reached with a valid "Bearer <token>" header (SecurityConfig)
        String accessToken = authorization.substring(JwtService.BEARER_PREFIX.length()).trim();
        authService.logout(user.getId(), accessToken, request.refreshToken());
        return ResponseEntity.noContent().build();
    }
}
