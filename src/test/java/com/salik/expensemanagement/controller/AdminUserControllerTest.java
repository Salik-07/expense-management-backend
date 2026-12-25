package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.request.ChangeRoleRequest;
import com.salik.expensemanagement.dto.request.ChangeStatusRequest;
import com.salik.expensemanagement.dto.request.CreateUserRequest;
import com.salik.expensemanagement.dto.response.PageResponse;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.exception.DuplicateEmailException;
import com.salik.expensemanagement.exception.LastAdminException;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.exception.UserHasExpensesException;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.security.JwtService;
import com.salik.expensemanagement.security.RestAccessDeniedHandler;
import com.salik.expensemanagement.security.RestAuthenticationEntryPoint;
import com.salik.expensemanagement.security.SecurityConfig;
import com.salik.expensemanagement.service.RevokedTokenService;
import com.salik.expensemanagement.service.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-layer tests for AdminUserController, with the real security setup (JWT filter + URL rules).
 * UserService is a mock, so these tests check status codes, JSON, validation and that only admins get in.
 */
@WebMvcTest(AdminUserController.class)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class})
class AdminUserControllerTest {

    private static final String USERS_URL = "/api/admin/users";
    private static final String ALI_TOKEN = "ali-token";
    private static final String SARA_TOKEN = "sara-token";
    private static final String ADMIN_TOKEN = "admin-token";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private UserService userService;

    // Needed by SecurityConfig and the JWT filter
    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @BeforeEach
    void scriptTokens() {
        givenToken(ALI_TOKEN, "ali-id", "ali@example.com", Role.EMPLOYEE);
        givenToken(SARA_TOKEN, "sara-id", "manager@example.com", Role.MANAGER);
        givenToken(ADMIN_TOKEN, "admin-id", "admin@example.com", Role.ADMIN);
    }

    // ---------- GET /api/admin/users ----------

    @Test
    void list_withRole_returns200AndPassesTheRoleAndNewestFirstSort() throws Exception {
        when(userService.getUsers(eq(Role.MANAGER), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(userResponse("sara-id", Role.MANAGER, true)), 0, 20, 1, 1));

        mockMvc.perform(get(USERS_URL).param("role", "MANAGER").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value("sara-id"))
                .andExpect(jsonPath("$.content[0].active").value(true))
                .andExpect(jsonPath("$.content[0].password").doesNotExist())
                .andExpect(jsonPath("$.totalElements").value(1));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(userService).getUsers(eq(Role.MANAGER), pageable.capture());
        assertThat(pageable.getValue().getSort().getOrderFor("createdAt").getDirection())
                .isEqualTo(Sort.Direction.DESC);
    }

    @Test
    void list_withoutRole_passesNoRole() throws Exception {
        when(userService.getUsers(isNull(), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get(USERS_URL).header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isOk());

        verify(userService).getUsers(isNull(), any(Pageable.class));
    }

    @Test
    void list_unknownRole_returns400ListingTheRoles() throws Exception {
        mockMvc.perform(get(USERS_URL).param("role", "BOSS").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.role").value("Must be one of: EMPLOYEE, MANAGER, ADMIN"));
    }

    // ---------- GET /api/admin/users/{id} ----------

    @Test
    void getOne_existingUser_returns200() throws Exception {
        when(userService.getUser("ali-id")).thenReturn(userResponse("ali-id", Role.EMPLOYEE, true));

        mockMvc.perform(get(USERS_URL + "/ali-id").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("EMPLOYEE"));
    }

    @Test
    void getOne_unknownId_returns404() throws Exception {
        when(userService.getUser("nope")).thenThrow(new ResourceNotFoundException("User", "nope"));

        mockMvc.perform(get(USERS_URL + "/nope").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("User not found with id nope"));
    }

    // ---------- POST /api/admin/users ----------

    @Test
    void create_manager_returns201WithLocationAndPassesTheAdminId() throws Exception {
        when(userService.createUser(any(CreateUserRequest.class), eq("admin-id")))
                .thenReturn(userResponse("sara-id", Role.MANAGER, true));
        String body = """
                { "name": "Sara Ahmed", "email": "sara@example.com", "password": "TempPass#2026", "role": "MANAGER" }""";

        mockMvc.perform(post(USERS_URL).header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/admin/users/sara-id"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.password").doesNotExist());

        ArgumentCaptor<CreateUserRequest> request = ArgumentCaptor.forClass(CreateUserRequest.class);
        verify(userService).createUser(request.capture(), eq("admin-id"));
        assertThat(request.getValue().role()).isEqualTo(Role.MANAGER);
    }

    @Test
    void create_invalidFields_returns400WithFieldMessagesAndSkipsService() throws Exception {
        String body = """
                { "name": "", "email": "not-an-email", "password": "short" }""";

        mockMvc.perform(post(USERS_URL).header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.email").value("Email must be a valid email address"))
                .andExpect(jsonPath("$.password").value("Password must be between 8 and 72 characters"))
                .andExpect(jsonPath("$.role").value("Role is required"));

        verify(userService, never()).createUser(any(), anyString());
    }

    @Test
    void create_duplicateEmail_returns409() throws Exception {
        when(userService.createUser(any(CreateUserRequest.class), eq("admin-id")))
                .thenThrow(new DuplicateEmailException());
        String body = """
                { "name": "Sara Ahmed", "email": "sara@example.com", "password": "TempPass#2026", "role": "ADMIN" }""";

        mockMvc.perform(post(USERS_URL).header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("An account with this email already exists"));
    }

    // ---------- PATCH /api/admin/users/{id}/role ----------

    @Test
    void changeRole_valid_returns200() throws Exception {
        when(userService.changeRole(eq("ali-id"), eq(new ChangeRoleRequest(Role.MANAGER)), eq("admin-id")))
                .thenReturn(userResponse("ali-id", Role.MANAGER, true));

        mockMvc.perform(patch(USERS_URL + "/ali-id/role").header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"role\": \"MANAGER\" }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("MANAGER"));
    }

    @Test
    void changeRole_missingRole_returns400() throws Exception {
        mockMvc.perform(patch(USERS_URL + "/ali-id/role").header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.role").value("Role is required"));
    }

    @Test
    void changeRole_lastActiveAdmin_returns409() throws Exception {
        when(userService.changeRole(eq("admin-id"), any(ChangeRoleRequest.class), eq("admin-id")))
                .thenThrow(new LastAdminException());

        mockMvc.perform(patch(USERS_URL + "/admin-id/role").header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"role\": \"EMPLOYEE\" }"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("At least one active admin must remain"));
    }

    // ---------- PATCH /api/admin/users/{id}/status ----------

    @Test
    void changeStatus_deactivate_returns200() throws Exception {
        when(userService.changeStatus(eq("ali-id"), eq(new ChangeStatusRequest(false)), eq("admin-id")))
                .thenReturn(userResponse("ali-id", Role.EMPLOYEE, false));

        mockMvc.perform(patch(USERS_URL + "/ali-id/status").header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"active\": false }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));
    }

    @Test
    void changeStatus_missingActive_returns400InsteadOfDeactivating() throws Exception {
        mockMvc.perform(patch(USERS_URL + "/ali-id/status").header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.active").value("Active is required (true or false)"));

        verify(userService, never()).changeStatus(anyString(), any(), anyString());
    }

    @Test
    void changeStatus_notTrueOrFalse_returns400() throws Exception {
        mockMvc.perform(patch(USERS_URL + "/ali-id/status").header("Authorization", "Bearer " + ADMIN_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"active\": \"maybe\" }"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.active").value("Must be true or false"));
    }

    // ---------- DELETE /api/admin/users/{id} ----------

    @Test
    void delete_userWithoutHistory_returns204WithNoBody() throws Exception {
        mockMvc.perform(delete(USERS_URL + "/ali-id").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(userService).deleteUser("ali-id", "admin-id");
    }

    @Test
    void delete_userWithExpenses_returns409() throws Exception {
        doThrow(new UserHasExpensesException()).when(userService).deleteUser("ali-id", "admin-id");

        mockMvc.perform(delete(USERS_URL + "/ali-id").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("This user has submitted or reviewed expenses. Deactivate the user instead"));
    }

    // ---------- Who may call it ----------

    @Test
    void employeeAndManager_get403_andServiceIsNeverCalled() throws Exception {
        for (String token : new String[] {ALI_TOKEN, SARA_TOKEN}) {
            mockMvc.perform(get(USERS_URL).header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
            mockMvc.perform(delete(USERS_URL + "/ali-id").header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden());
        }
        verify(userService, never()).getUsers(any(), any());
        verify(userService, never()).deleteUser(anyString(), anyString());
    }

    @Test
    void noToken_returns401() throws Exception {
        mockMvc.perform(get(USERS_URL)).andExpect(status().isUnauthorized());
    }

    // ---------- Helpers ----------

    private void givenToken(String token, String id, String email, Role role) {
        when(jwtService.extractEmail(token)).thenReturn(email);
        when(userDetailsService.loadUserByUsername(email)).thenReturn(new CustomUserDetails(
                new User(id, "Test User", email, "$2a$10$hash", role, true, Instant.now())));
    }

    private static UserResponse userResponse(String id, Role role, boolean active) {
        return new UserResponse(id, "Test User", id + "@example.com", role, active,
                Instant.parse("2026-12-08T10:15:30Z"));
    }
}
