package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.request.RegisterRequest;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.exception.DuplicateEmailException;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.security.SecurityConfig;
import com.salik.expensemanagement.service.AuthService;
import com.salik.expensemanagement.service.UserService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;

import static org.mockito.ArgumentMatchers.any;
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
 * Spring Security (with our SecurityConfig imported). No MongoDB, no services: UserService is
 * replaced by a Mockito mock (@MockitoBean) whose answers each test scripts.
 */
@WebMvcTest(AuthController.class)
@Import(SecurityConfig.class)
class AuthControllerTest {

    @Autowired // field injection is fine in tests; the no-field-injection rule is for application code
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    @MockitoBean
    private AuthService authService;

    // SecurityConfig defines a real AuthenticationManager that needs CustomUserDetailsService (and so MongoDB).
    // @WebMvcTest doesn't load services, so the manager is replaced by a mock here.
    @MockitoBean
    private AuthenticationManager authenticationManager;

    private static final String VALID_BODY =
            "{\"name\":\"Ali Khan\",\"email\":\"ali@example.com\",\"password\":\"password123\"}";

    @Test
    void register_validRequest_returns201WithUserAndNoPassword() throws Exception {
        when(userService.register(any(RegisterRequest.class))).thenReturn(new UserResponse(
                "u1", "Ali Khan", "ali@example.com", Role.EMPLOYEE, Instant.parse("2026-12-08T10:15:30Z")));

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value("u1"))
                .andExpect(jsonPath("$.email").value("ali@example.com"))
                .andExpect(jsonPath("$.role").value("EMPLOYEE"))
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
                "u1", "Ali Khan", "ali@example.com", Role.EMPLOYEE, Instant.now()));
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
                "u1", "Ali Khan", "ali@example.com", Role.EMPLOYEE, Instant.now()));

        mockMvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated());
    }
}
