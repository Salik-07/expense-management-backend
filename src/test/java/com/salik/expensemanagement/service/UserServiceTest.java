package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.ChangeRoleRequest;
import com.salik.expensemanagement.dto.request.ChangeStatusRequest;
import com.salik.expensemanagement.dto.request.CreateUserRequest;
import com.salik.expensemanagement.dto.request.RegisterRequest;
import com.salik.expensemanagement.dto.response.PageResponse;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.exception.DuplicateEmailException;
import com.salik.expensemanagement.exception.LastAdminException;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.exception.UserHasExpensesException;
import com.salik.expensemanagement.mapper.UserMapper;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.ExpenseRepository;
import com.salik.expensemanagement.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for UserService: plain JUnit + Mockito, no Spring, no database.
 *
 * @Mock creates a fake object whose answers we script with when(...).thenReturn(...),
 * and whose calls we check afterwards with verify(...).
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private ExpenseRepository expenseRepository;

    private UserService userService;

    @BeforeEach
    void setUp() {
        // The mapper has no dependencies, so the real one is used.
        userService = new UserService(userRepository, passwordEncoder, new UserMapper(), refreshTokenService,
                expenseRepository);
    }

    @Test
    void register_validRequest_savesHashedEmployeeAndReturnsResponse() {
        RegisterRequest request = new RegisterRequest("Ali Khan", "ali@example.com", "password123");
        when(userRepository.existsByEmail("ali@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("$2a$10$hashed");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User toSave = invocation.getArgument(0);
            toSave.setId("u1"); // pretend MongoDB generated an id
            return toSave;
        });

        UserResponse response = userService.register(request);

        // What was handed to MongoDB
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getPassword()).isEqualTo("$2a$10$hashed"); // the hash, never "password123"
        assertThat(saved.getValue().getRole()).isEqualTo(Role.EMPLOYEE);
        assertThat(saved.getValue().isActive()).isTrue();
        assertThat(saved.getValue().getCreatedAt()).isNotNull();

        // What goes back to the client
        assertThat(response.id()).isEqualTo("u1");
        assertThat(response.name()).isEqualTo("Ali Khan");
        assertThat(response.email()).isEqualTo("ali@example.com");
        assertThat(response.role()).isEqualTo(Role.EMPLOYEE);
        assertThat(response.createdAt()).isEqualTo(saved.getValue().getCreatedAt());
    }

    @Test
    void register_mixedCaseEmail_isStoredLowerCase() {
        RegisterRequest request = new RegisterRequest("Ali Khan", "Ali@Example.COM", "password123");
        when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$hashed");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        userService.register(request);

        // The duplicate check and the saved document both use the lower-case email
        verify(userRepository).existsByEmail("ali@example.com");
        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getEmail()).isEqualTo("ali@example.com");
    }

    @Test
    void register_existingEmail_throwsDuplicateEmailAndSavesNothing() {
        RegisterRequest request = new RegisterRequest("Ali Khan", "ali@example.com", "password123");
        when(userRepository.existsByEmail("ali@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.register(request))
                .isInstanceOf(DuplicateEmailException.class)
                .hasMessage("An account with this email already exists");

        verify(userRepository, never()).save(any());
        verify(passwordEncoder, never()).encode(anyString()); // no wasted hashing either
    }

    // ---------- Admin: create ----------

    @Test
    void createUser_manager_savesTheChosenRoleWithAHashedPasswordAndActive() {
        CreateUserRequest request = new CreateUserRequest("Sara Ahmed", "Sara@Example.com", "TempPass#2026",
                Role.MANAGER);
        when(userRepository.existsByEmail("sara@example.com")).thenReturn(false);
        when(passwordEncoder.encode("TempPass#2026")).thenReturn("$2a$10$hash");
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0);
            user.setId("sara-id");
            return user;
        });

        UserResponse response = userService.createUser(request, "admin-id");

        ArgumentCaptor<User> saved = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo(Role.MANAGER);
        assertThat(saved.getValue().getEmail()).isEqualTo("sara@example.com");
        assertThat(saved.getValue().getPassword()).isEqualTo("$2a$10$hash");
        assertThat(saved.getValue().isActive()).isTrue();
        assertThat(response.id()).isEqualTo("sara-id");
        assertThat(response.role()).isEqualTo(Role.MANAGER);
    }

    @Test
    void createUser_duplicateEmail_throwsAndSavesNothing() {
        CreateUserRequest request = new CreateUserRequest("Sara Ahmed", "sara@example.com", "TempPass#2026",
                Role.ADMIN);
        when(userRepository.existsByEmail("sara@example.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.createUser(request, "admin-id"))
                .isInstanceOf(DuplicateEmailException.class);
        verify(userRepository, never()).save(any());
    }

    // ---------- Admin: list and view ----------

    @Test
    void getUsers_withRole_listsOnlyThatRole() {
        Pageable pageable = PageRequest.of(0, 20);
        when(userRepository.findByRole(Role.MANAGER, pageable))
                .thenReturn(new PageImpl<>(List.of(user("sara-id", Role.MANAGER, true)), pageable, 1));

        PageResponse<UserResponse> page = userService.getUsers(Role.MANAGER, pageable);

        assertThat(page.content()).extracting(UserResponse::id).containsExactly("sara-id");
        assertThat(page.totalElements()).isEqualTo(1);
        verify(userRepository, never()).findAll(any(Pageable.class));
    }

    @Test
    void getUsers_withoutRole_listsEveryone() {
        Pageable pageable = PageRequest.of(0, 20);
        when(userRepository.findAll(pageable)).thenReturn(new PageImpl<>(
                List.of(user("ali-id", Role.EMPLOYEE, true), user("admin-id", Role.ADMIN, true)), pageable, 2));

        assertThat(userService.getUsers(null, pageable).totalElements()).isEqualTo(2);
    }

    @Test
    void getUser_unknownId_throwsNotFound() {
        when(userRepository.findById("nope")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.getUser("nope"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("User not found with id nope");
    }

    // ---------- Admin: change role ----------

    @Test
    void changeRole_promoteEmployee_savesTheNewRole() {
        givenStoredUser(user("ali-id", Role.EMPLOYEE, true));
        givenSaveReturnsUser();

        UserResponse response = userService.changeRole("ali-id", new ChangeRoleRequest(Role.MANAGER), "admin-id");

        assertThat(response.role()).isEqualTo(Role.MANAGER);
    }

    @Test
    void changeRole_lastActiveAdmin_throws409AndSavesNothing() {
        givenStoredUser(user("admin-id", Role.ADMIN, true));
        when(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> userService.changeRole("admin-id", new ChangeRoleRequest(Role.MANAGER), "admin-id"))
                .isInstanceOf(LastAdminException.class)
                .hasMessage("At least one active admin must remain");
        verify(userRepository, never()).save(any());
    }

    @Test
    void changeRole_adminWhileAnotherActiveAdminExists_isAllowed() {
        givenStoredUser(user("admin-id", Role.ADMIN, true));
        when(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(2L);
        givenSaveReturnsUser();

        UserResponse response = userService.changeRole("admin-id", new ChangeRoleRequest(Role.MANAGER), "admin-2");

        assertThat(response.role()).isEqualTo(Role.MANAGER);
    }

    @Test
    void changeRole_deactivatedAdmin_isAllowedWithoutCountingAdmins() {
        givenStoredUser(user("old-admin", Role.ADMIN, false)); // can't log in, so not one of the active admins
        givenSaveReturnsUser();

        UserResponse response = userService.changeRole("old-admin", new ChangeRoleRequest(Role.EMPLOYEE), "admin-id");

        assertThat(response.role()).isEqualTo(Role.EMPLOYEE);
        verify(userRepository, never()).countByRoleAndActiveTrue(any());
    }

    // ---------- Admin: deactivate / reactivate ----------

    @Test
    void changeStatus_deactivate_savesInactiveAndRevokesAllRefreshTokens() {
        givenStoredUser(user("ali-id", Role.EMPLOYEE, true));
        givenSaveReturnsUser();

        UserResponse response = userService.changeStatus("ali-id", new ChangeStatusRequest(false), "admin-id");

        assertThat(response.active()).isFalse();
        verify(refreshTokenService).revokeAllForUser("ali-id");
    }

    @Test
    void changeStatus_reactivate_savesActiveAndRevokesNothing() {
        givenStoredUser(user("ali-id", Role.EMPLOYEE, false));
        givenSaveReturnsUser();

        UserResponse response = userService.changeStatus("ali-id", new ChangeStatusRequest(true), "admin-id");

        assertThat(response.active()).isTrue();
        verify(refreshTokenService, never()).revokeAllForUser(anyString());
    }

    @Test
    void changeStatus_alreadyInThatState_changesNothing() {
        givenStoredUser(user("ali-id", Role.EMPLOYEE, false));

        userService.changeStatus("ali-id", new ChangeStatusRequest(false), "admin-id");

        verify(userRepository, never()).save(any());
        verify(refreshTokenService, never()).revokeAllForUser(anyString());
    }

    @Test
    void changeStatus_deactivateLastActiveAdmin_throws409() {
        givenStoredUser(user("admin-id", Role.ADMIN, true));
        when(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> userService.changeStatus("admin-id", new ChangeStatusRequest(false), "admin-id"))
                .isInstanceOf(LastAdminException.class);
        verify(userRepository, never()).save(any());
        verify(refreshTokenService, never()).revokeAllForUser(anyString());
    }

    // ---------- Admin: delete ----------

    @Test
    void deleteUser_withExpenseHistory_throws409AndDeletesNothing() {
        givenStoredUser(user("ali-id", Role.EMPLOYEE, true));
        when(expenseRepository.existsBySubmittedByOrReviewedBy("ali-id", "ali-id")).thenReturn(true);

        assertThatThrownBy(() -> userService.deleteUser("ali-id", "admin-id"))
                .isInstanceOf(UserHasExpensesException.class)
                .hasMessage("This user has submitted or reviewed expenses. Deactivate the user instead");
        verify(userRepository, never()).delete(any());
        verify(refreshTokenService, never()).deleteAllForUser(anyString());
    }

    @Test
    void deleteUser_noHistory_deletesTheUserAndTheirRefreshTokens() {
        User ali = user("ali-id", Role.EMPLOYEE, true);
        givenStoredUser(ali);
        when(expenseRepository.existsBySubmittedByOrReviewedBy("ali-id", "ali-id")).thenReturn(false);

        userService.deleteUser("ali-id", "admin-id");

        verify(refreshTokenService).deleteAllForUser("ali-id");
        verify(userRepository).delete(ali);
    }

    @Test
    void deleteUser_lastActiveAdmin_throws409AndDeletesNothing() {
        givenStoredUser(user("admin-id", Role.ADMIN, true));
        when(expenseRepository.existsBySubmittedByOrReviewedBy("admin-id", "admin-id")).thenReturn(false);
        when(userRepository.countByRoleAndActiveTrue(Role.ADMIN)).thenReturn(1L);

        assertThatThrownBy(() -> userService.deleteUser("admin-id", "admin-id"))
                .isInstanceOf(LastAdminException.class);
        verify(userRepository, never()).delete(any());
    }

    // ---------- Helpers ----------

    private void givenStoredUser(User user) {
        when(userRepository.findById(user.getId())).thenReturn(Optional.of(user));
    }

    private void givenSaveReturnsUser() {
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static User user(String id, Role role, boolean active) {
        return new User(id, "Test User", id + "@example.com", "$2a$10$hash", role, active,
                Instant.parse("2026-12-01T00:00:00Z"));
    }
}
