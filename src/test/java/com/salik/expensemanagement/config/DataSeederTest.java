package com.salik.expensemanagement.config;

import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for DataSeeder: the repository is a mock, the password encoder is the real BCrypt one.
 */
@ExtendWith(MockitoExtension.class)
class DataSeederTest {

    @Mock
    private UserRepository userRepository;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private DataSeeder dataSeeder;

    @BeforeEach
    void setUp() {
        dataSeeder = new DataSeeder(userRepository, passwordEncoder);
    }

    @Test
    @SuppressWarnings("unchecked")
    void run_emptyDatabase_createsOneActiveUserPerRoleWithHashedPasswords() {
        when(userRepository.count()).thenReturn(0L);
        when(userRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));

        dataSeeder.run();

        ArgumentCaptor<List<User>> saved = ArgumentCaptor.forClass(List.class);
        verify(userRepository).saveAll(saved.capture());
        List<User> users = saved.getValue();

        assertThat(users).extracting(User::getEmail)
                .containsExactly("admin@example.com", "manager@example.com", "ali@example.com");
        assertThat(users).extracting(User::getRole).containsExactly(Role.ADMIN, Role.MANAGER, Role.EMPLOYEE);
        assertThat(users).allMatch(User::isActive);
        assertThat(users).allMatch(u -> u.getCreatedAt() != null);

        // Stored as BCrypt hashes that match the documented dev passwords
        assertThat(users.get(0).getPassword()).startsWith("$2a$");
        assertThat(passwordEncoder.matches("Admin@12345", users.get(0).getPassword())).isTrue();
        assertThat(passwordEncoder.matches("Manager@12345", users.get(1).getPassword())).isTrue();
        assertThat(passwordEncoder.matches("password123", users.get(2).getPassword())).isTrue();
    }

    @Test
    void run_databaseAlreadyHasUsers_addsNothing() {
        when(userRepository.count()).thenReturn(1L);

        dataSeeder.run();

        verify(userRepository, never()).saveAll(anyList());
    }
}
