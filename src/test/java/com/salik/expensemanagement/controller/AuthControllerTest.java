package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.request.LoginRequest;
import com.salik.expensemanagement.dto.request.RefreshRequest;
import com.salik.expensemanagement.dto.request.RegisterRequest;
import com.salik.expensemanagement.dto.response.LoginResponse;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.exception.DuplicateEmailException;
import com.salik.expensemanagement.exception.InvalidRefreshTokenException;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.security.JwtService;
import com.salik.expensemanagement.security.RestAccessDeniedHandler;
import com.salik.expensemanagement.security.RestAuthenticationEntryPoint;
import com.salik.expensemanagement.security.SecurityConfig;
import com.salik.expensemanagement.service.AuthService;
import com.salik.expensemanagement.service.RevokedTokenService;
import com.salik.expensemanagement.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-layer tests for AuthController.
 *
 * @WebMvcTest starts only the web layer: this controller, GlobalExceptionHandler, Jackson and
 * Spring Security (with our SecurityConfig imported). No MongoDB, no services: UserService and
 * AuthService are replaced by Mockito mocks (@MockitoBean) whose answers each test scripts.
 */
@WebMvcTest(AuthController.class)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class})
class AuthControllerTest {

    @Autowired // field injection is fine in tests; the no-field-injection rule is for application code
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private AuthService authService;

    // SecurityConfig needs these for its AuthenticationManager and JWT filter.
    // @WebMvcTest doesn't load services (or MongoDB), so they are replaced by mocks here.
    @MockitoBean
    private AuthenticationManager authenticationManager;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    private static final String VALID_BODY =
            "{\"name\":\"Ali Khan\",\"email\":\"ali@example.com\",\"password\":\"password123\"}";

    @Test
    void register_validRequest_returns201WithUserAndNoPassword() throws Exception {
        when(userService.register(any(RegisterRequest.class))).thenReturn(new UserResponse(
                "u1", "Ali Khan", "ali@example.com", Role.EMPLOYEE, true, Instant.parse("2026-12-08T10:15:30Z")));

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("u1"))
                .andExpect(jsonPath("$.email").value("ali@example.com"))
                .andExpect(jsonPath("$.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.createdAt").value("2026-12-08T10:15:30Z")) // ISO-8601, UTC
                .andExpect(jsonPath("$.password").doesNotExist());
    }

    @Test
    void register_duplicateEmail_returns409() throws Exception {
        when(userService.register(any(RegisterRequest.class))).thenThrow(new DuplicateEmailException());

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("An account with this email already exists"));
    }

    @Test
    void register_invalidFields_returns400WithFieldMessagesAndSkipsService() throws Exception {
        String body = "{\"name\":\"Ali Khan\",\"email\":\"not-an-email\",\"password\":\"short\"}";

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.email").value("Email must be a valid email address"))
                .andExpect(jsonPath("$.password").value("Password must be between 8 and 72 characters"));

        verify(userService, never()).register(any());
    }

    @Test
    void register_roleAdminInBody_isIgnoredAndStillCreatesEmployee() throws Exception {
        when(userService.register(any(RegisterRequest.class))).thenReturn(new UserResponse(
                "u1", "Ali Khan", "ali@example.com", Role.EMPLOYEE, true, Instant.now()));
        String body = "{\"name\":\"Ali Khan\",\"email\":\"ali@example.com\",\"password\":\"password123\","
                + "\"role\":\"ADMIN\"}";

        // The unknown "role" field must not cause an error, and the request has no way to carry it (D1)
        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("EMPLOYEE"));
    }

    @Test
    void register_noLoginNeeded_isPublic() throws Exception {
        // No token or login of any kind: SecurityConfig must let /api/auth/register through
        when(userService.register(any(RegisterRequest.class))).thenReturn(new UserResponse(
                "u1", "Ali Khan", "ali@example.com", Role.EMPLOYEE, true, Instant.now()));

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated());
    }

    // ---------- login ----------

    private static final String LOGIN_BODY = "{\"email\":\"ali@example.com\",\"password\":\"password123\"}";

    @Test
    void login_validCredentials_returns200WithBearerToken() throws Exception {
        when(authService.login(any(LoginRequest.class))).thenReturn(LoginResponse.bearer("header.payload.signature", 3600, "raw-refresh-token"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("header.payload.signature"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(3600))
                .andExpect(jsonPath("$.refreshToken").value("raw-refresh-token"));
    }

    @Test
    void login_wrongPasswordOrUnknownEmail_returns401() throws Exception {
        // Spring reports both cases as BadCredentialsException
        when(authService.login(any(LoginRequest.class))).thenThrow(new BadCredentialsException("Bad credentials"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void login_deactivatedUser_returnsSame401Message() throws Exception {
        // Spring's own message would be "User is disabled"; we must not reveal that the account exists (D13)
        when(authService.login(any(LoginRequest.class))).thenThrow(new DisabledException("User is disabled"));

        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(LOGIN_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void login_missingFields_returns400AndSkipsService() throws Exception {
        mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.email").value("Email is required"))
                .andExpect(jsonPath("$.password").value("Password is required"));

        verify(authService, never()).login(any());
    }

    // ---------- refresh ----------

    private static final String REFRESH_BODY = "{\"refreshToken\":\"old-refresh\"}";

    @Test
    void refresh_validToken_returns200WithNewPair() throws Exception {
        when(authService.refresh(any(RefreshRequest.class)))
                .thenReturn(LoginResponse.bearer("new.jwt.token", 3600, "new-refresh"));

        // Public: no Authorization header needed (the access token may already have expired)
        mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON).content(REFRESH_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").value("new.jwt.token"))
                .andExpect(jsonPath("$.refreshToken").value("new-refresh"));
    }

    @Test
    void refresh_revokedToken_returns401() throws Exception {
        // e.g. the refresh token was already used once (rotation) or the user logged out
        when(authService.refresh(any(RefreshRequest.class))).thenThrow(new InvalidRefreshTokenException());

        mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON).content(REFRESH_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.message").value("Invalid or expired refresh token"));
    }

    @Test
    void refresh_missingToken_returns400AndSkipsService() throws Exception {
        mockMvc.perform(post("/api/auth/refresh").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.refreshToken").value("Refresh token is required"));

        verify(authService, never()).refresh(any());
    }

    // ---------- logout ----------

    @Test
    void logout_withValidToken_returns204AndRevokesBothTokens() throws Exception {
        // Script the JWT filter's mocks so "access.jwt.token" belongs to Ali
        when(jwtService.extractEmail("access.jwt.token")).thenReturn("ali@example.com");
        when(userDetailsService.loadUserByUsername("ali@example.com")).thenReturn(new CustomUserDetails(
                new User("u1", "Ali Khan", "ali@example.com", "$2a$10$hash", Role.EMPLOYEE, true, Instant.now())));

        mockMvc.perform(post("/api/auth/logout")
                        .header("Authorization", "Bearer access.jwt.token")
                        .contentType(MediaType.APPLICATION_JSON).content(REFRESH_BODY))
                .andExpect(status().isNoContent());

        verify(authService).logout("u1", "access.jwt.token", "old-refresh");
    }

    @Test
    void logout_noToken_returns401AndSkipsService() throws Exception {
        // Unlike register/login/refresh, logout is not public
        mockMvc.perform(post("/api/auth/logout").contentType(MediaType.APPLICATION_JSON).content(REFRESH_BODY))
                .andExpect(status().isUnauthorized());

        verify(authService, never()).logout(anyString(), anyString(), anyString());
    }
}
