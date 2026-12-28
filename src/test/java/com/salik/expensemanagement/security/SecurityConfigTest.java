package com.salik.expensemanagement.security;

import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.service.RevokedTokenService;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests the whole security setup working together: JwtAuthenticationFilter, the URL rules in
 * SecurityConfig, the 401/403 JSON handlers and GlobalExceptionHandler.
 *
 * The real expense endpoints don't exist yet, so ProbeController (below) answers "ok" on the same
 * paths. JwtService and UserDetailsService are mocks: each "token" string is scripted to belong to
 * a user with a given role, so no real JWTs or MongoDB are needed.
 */
@WebMvcTest(SecurityConfigTest.ProbeController.class)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class,
        SecurityConfigTest.ProbeController.class})
class SecurityConfigTest {

    private static final String EMPLOYEE = "employee-token";
    private static final String MANAGER = "manager-token";
    private static final String ADMIN = "admin-token";
    private static final String DEACTIVATED = "deactivated-token";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean // answers false ("not logged out") unless a test says otherwise
    private RevokedTokenService revokedTokenService;

    @BeforeEach
    void scriptTokens() {
        givenToken(EMPLOYEE, "emp@example.com", Role.EMPLOYEE, true);
        givenToken(MANAGER, "mgr@example.com", Role.MANAGER, true);
        givenToken(ADMIN, "adm@example.com", Role.ADMIN, true);
        givenToken(DEACTIVATED, "old@example.com", Role.EMPLOYEE, false);
    }

    // ---------- 401: not logged in ----------

    @Test
    void protectedUrl_noToken_returns401Json() throws Exception {
        mockMvc.perform(get("/api/expenses/my"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.status").value(401))
                .andExpect(jsonPath("$.error").value("Unauthorized"))
                .andExpect(jsonPath("$.path").value("/api/expenses/my"));
    }

    @Test
    void protectedUrl_malformedToken_returns401() throws Exception {
        when(jwtService.extractEmail("garbage")).thenThrow(new MalformedJwtException("bad token"));

        mockMvc.perform(get("/api/expenses/my").header("Authorization", "Bearer garbage"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void protectedUrl_expiredToken_returns401() throws Exception {
        when(jwtService.extractEmail("expired")).thenThrow(new ExpiredJwtException(null, null, "expired"));

        mockMvc.perform(get("/api/expenses/my").header("Authorization", "Bearer expired"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedUrl_tokenOfDeactivatedUser_returns401() throws Exception {
        mockMvc.perform(get("/api/expenses/my").header("Authorization", "Bearer " + DEACTIVATED))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void protectedUrl_tokenUsedToLogOut_returns401() throws Exception {
        // The token is still correctly signed and not expired, but its id is in revoked_tokens
        when(jwtService.extractTokenId(EMPLOYEE)).thenReturn("jti-logged-out");
        when(revokedTokenService.isRevoked("jti-logged-out")).thenReturn(true);

        mockMvc.perform(get("/api/expenses/my").header("Authorization", "Bearer " + EMPLOYEE))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void protectedUrl_notBearerScheme_returns401() throws Exception {
        mockMvc.perform(get("/api/expenses/my").header("Authorization", "Basic " + EMPLOYEE))
                .andExpect(status().isUnauthorized());
    }

    // ---------- public URLs ----------

    @Test
    void publicUrl_noToken_isAllowed() throws Exception {
        mockMvc.perform(get("/api/auth/probe"))
                .andExpect(status().isOk());
    }

    @Test
    void publicUrl_badToken_isStillAllowed() throws Exception {
        // A bad token only makes the request anonymous; it doesn't block public URLs like login
        when(jwtService.extractEmail("garbage")).thenThrow(new MalformedJwtException("bad token"));

        mockMvc.perform(get("/api/auth/probe").header("Authorization", "Bearer garbage"))
                .andExpect(status().isOk());
    }

    @Test
    void swaggerUrls_noToken_areAllowed() throws Exception {
        // The page, its files and the API description it loads, as a browser asks for them
        for (String url : new String[]{"/swagger-ui.html", "/swagger-ui/index.html", "/v3/api-docs",
                "/v3/api-docs/swagger-config"}) {
            mockMvc.perform(get(url))
                    .andExpect(status().isOk());
        }
    }

    @Test
    void swaggerUrls_doNotOpenTheApi() throws Exception {
        // Opening the docs must not open anything else: an API URL still needs a token
        mockMvc.perform(get("/api/expenses/my"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/v3/other"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- 403: logged in, wrong role ----------

    @Test
    void employee_approve_returns403Json() throws Exception {
        mockMvc.perform(patch("/api/expenses/e1/approve").header("Authorization", "Bearer " + EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("You do not have permission to perform this action"))
                .andExpect(jsonPath("$.path").value("/api/expenses/e1/approve"));
    }

    @Test
    void employee_pendingQueue_returns403() throws Exception {
        // /api/expenses/pending must be matched before the general "any logged-in user" rule
        mockMvc.perform(get("/api/expenses/pending").header("Authorization", "Bearer " + EMPLOYEE))
                .andExpect(status().isForbidden());
    }

    @Test
    void manager_myExpenses_returns403() throws Exception {
        mockMvc.perform(get("/api/expenses/my").header("Authorization", "Bearer " + MANAGER))
                .andExpect(status().isForbidden());
    }

    @Test
    void manager_adminOnlyUrls_return403() throws Exception {
        mockMvc.perform(delete("/api/expenses/e1").header("Authorization", "Bearer " + MANAGER))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/reports/system").header("Authorization", "Bearer " + MANAGER))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + MANAGER))
                .andExpect(status().isForbidden());
    }

    // ---------- allowed ----------

    @Test
    void employee_myExpenses_isAllowed() throws Exception {
        mockMvc.perform(get("/api/expenses/my").header("Authorization", "Bearer " + EMPLOYEE))
                .andExpect(status().isOk());
    }

    @Test
    void managerAndAdmin_approve_isAllowed() throws Exception {
        mockMvc.perform(patch("/api/expenses/e1/approve").header("Authorization", "Bearer " + MANAGER))
                .andExpect(status().isOk());
        mockMvc.perform(patch("/api/expenses/e1/approve").header("Authorization", "Bearer " + ADMIN))
                .andExpect(status().isOk());
    }

    @Test
    void admin_adminOnlyUrls_areAllowed() throws Exception {
        mockMvc.perform(delete("/api/expenses/e1").header("Authorization", "Bearer " + ADMIN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/reports/system").header("Authorization", "Bearer " + ADMIN))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/admin/users").header("Authorization", "Bearer " + ADMIN))
                .andExpect(status().isOk());
    }

    @Test
    void anyRole_viewExpense_isAllowed() throws Exception {
        for (String token : new String[]{EMPLOYEE, MANAGER, ADMIN}) {
            mockMvc.perform(get("/api/expenses/e1").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk());
        }
    }

    // ---------- 403 from a service (ownership check) ----------

    @Test
    void serviceRefusesAccess_returns403JsonNot500() throws Exception {
        // From Phase 3, services throw AccessDeniedException for "not your expense"
        mockMvc.perform(get("/api/expenses/someone-elses").header("Authorization", "Bearer " + EMPLOYEE))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("You do not have permission to perform this action"));
    }

    // ---------- helpers ----------

    /** Scripts the mocks so that "Bearer <token>" belongs to a user with this role. */
    private void givenToken(String token, String email, Role role, boolean active) {
        when(jwtService.extractEmail(token)).thenReturn(email);
        when(userDetailsService.loadUserByUsername(email)).thenReturn(new CustomUserDetails(
                new User("id-" + role, "Test User", email, "$2a$10$hash", role, active, Instant.now())));
    }

    /** Stand-in for the real controllers that arrive in Phase 3: same paths, just answers "ok". */
    @RestController
    static class ProbeController {

        @GetMapping("/api/auth/probe")
        String publicProbe() {
            return "ok";
        }

        @GetMapping("/api/expenses/my")
        String myExpenses() {
            return "ok";
        }

        @GetMapping("/api/expenses/pending")
        String pending() {
            return "ok";
        }

        @GetMapping("/api/expenses/{id}")
        String viewExpense(@PathVariable String id) {
            if (id.equals("someone-elses")) {
                throw new AccessDeniedException("Not the owner");
            }
            return "ok";
        }

        @PatchMapping("/api/expenses/{id}/approve")
        String approve(@PathVariable String id) {
            return "ok";
        }

        @DeleteMapping("/api/expenses/{id}")
        String deleteExpense(@PathVariable String id) {
            return "ok";
        }

        @GetMapping("/api/reports/system")
        String systemReport() {
            return "ok";
        }

        @GetMapping("/api/admin/users")
        String users() {
            return "ok";
        }

        // Stand-ins for springdoc's URLs (springdoc isn't started in this test)
        @GetMapping({"/swagger-ui.html", "/swagger-ui/index.html", "/v3/api-docs", "/v3/api-docs/swagger-config",
                "/v3/other"})
        String swagger() {
            return "ok";
        }
    }
}
