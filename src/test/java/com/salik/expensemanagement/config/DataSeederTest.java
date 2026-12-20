package com.salik.expensemanagement.config;

import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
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
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for DataSeeder: the repositories are mocks, the password encoder is the real BCrypt one.
 */
@ExtendWith(MockitoExtension.class)
class DataSeederTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private ExpenseRepository expenseRepository;

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    private DataSeeder dataSeeder;

    @BeforeEach
    void setUp() {
        dataSeeder = new DataSeeder(userRepository, expenseRepository, passwordEncoder);
    }

    @Test
    @SuppressWarnings("unchecked")
    void run_emptyDatabase_createsOneActiveUserPerRoleWithHashedPasswords() {
        givenEmptyDatabase();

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
    @SuppressWarnings("unchecked")
    void run_emptyDatabase_createsSampleExpensesForAliReviewedBySara() {
        givenEmptyDatabase();

        dataSeeder.run();

        ArgumentCaptor<List<Expense>> saved = ArgumentCaptor.forClass(List.class);
        verify(expenseRepository).saveAll(saved.capture());
        List<Expense> expenses = saved.getValue();

        assertThat(expenses).hasSize(7);
        assertThat(expenses).allMatch(e -> e.getSubmittedBy().equals("id-ali@example.com"));
        assertThat(expenses).extracting(Expense::getCategory).contains(ExpenseCategory.values()); // every category
        assertThat(expenses).filteredOn(e -> e.getStatus() == ExpenseStatus.PENDING).hasSize(3);
        assertThat(expenses).filteredOn(e -> e.getStatus() == ExpenseStatus.APPROVED).hasSize(2);
        assertThat(expenses).filteredOn(e -> e.getStatus() == ExpenseStatus.REJECTED).hasSize(1);
        assertThat(expenses).filteredOn(e -> e.getStatus() == ExpenseStatus.CANCELLED).hasSize(1);

        // Reviewed expenses name Sara and a review time; the rejected one has a reason
        assertThat(expenses).filteredOn(e -> e.getStatus() == ExpenseStatus.APPROVED
                        || e.getStatus() == ExpenseStatus.REJECTED)
                .allMatch(e -> e.getReviewedBy().equals("id-manager@example.com") && e.getReviewedAt() != null);
        assertThat(expenses).filteredOn(e -> e.getStatus() == ExpenseStatus.REJECTED)
                .allMatch(e -> e.getRejectionReason() != null);

        // Never in the future, and submitted after the money was spent
        Instant now = Instant.now();
        assertThat(expenses).allMatch(e -> !e.getExpenseDate().isAfter(now)
                && !e.getCreatedAt().isBefore(e.getExpenseDate())
                && !e.getCreatedAt().isAfter(now));
    }

    @Test
    void run_databaseAlreadyHasUsers_addsNothing() {
        when(userRepository.count()).thenReturn(1L);

        dataSeeder.run();

        verify(userRepository, never()).saveAll(anyList());
        verify(expenseRepository, never()).saveAll(anyList());
    }

    /** Empty database; saving users gives each one an id like MongoDB would ("id-" + email). */
    @SuppressWarnings("unchecked")
    private void givenEmptyDatabase() {
        when(userRepository.count()).thenReturn(0L);
        when(userRepository.saveAll(anyList())).thenAnswer(invocation -> {
            List<User> users = invocation.getArgument(0);
            users.forEach(u -> u.setId("id-" + u.getEmail()));
            return users;
        });
        when(expenseRepository.saveAll(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
    }
}
