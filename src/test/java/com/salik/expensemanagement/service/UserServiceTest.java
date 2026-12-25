package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.RegisterRequest;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.exception.DuplicateEmailException;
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
import org.springframework.security.crypto.password.PasswordEncoder;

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
}
