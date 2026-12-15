package com.salik.expensemanagement.security;

import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Unit tests for CustomUserDetailsService (and the CustomUserDetails it builds).
 */
@ExtendWith(MockitoExtension.class)
class CustomUserDetailsServiceTest {

    @Mock
    private UserRepository userRepository;

    @InjectMocks // creates the service and passes the mock above into its constructor
    private CustomUserDetailsService customUserDetailsService;

    @Test
    void loadUserByUsername_knownEmailInAnyCase_returnsUserWithRole() {
        when(userRepository.findByEmail("ali@example.com")).thenReturn(Optional.of(new User(
                "u1", "Ali Khan", "ali@example.com", "$2a$10$hash", Role.MANAGER, true, Instant.now())));

        UserDetails details = customUserDetailsService.loadUserByUsername(" Ali@Example.COM ");

        assertThat(details.getUsername()).isEqualTo("ali@example.com");
        assertThat(details.getPassword()).isEqualTo("$2a$10$hash");
        assertThat(details.getAuthorities()).extracting("authority").containsExactly("ROLE_MANAGER");
        assertThat(details.isEnabled()).isTrue();
        assertThat(((CustomUserDetails) details).getId()).isEqualTo("u1");
    }

    @Test
    void loadUserByUsername_deactivatedUser_isNotEnabled() {
        when(userRepository.findByEmail("sara@example.com")).thenReturn(Optional.of(new User(
                "u2", "Sara Ahmed", "sara@example.com", "$2a$10$hash", Role.EMPLOYEE, false, Instant.now())));

        // Spring Security refuses the login when isEnabled() is false (D14)
        assertThat(customUserDetailsService.loadUserByUsername("sara@example.com").isEnabled()).isFalse();
    }

    @Test
    void loadUserByUsername_unknownEmail_throwsUsernameNotFound() {
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> customUserDetailsService.loadUserByUsername("nobody@example.com"))
                .isInstanceOf(UsernameNotFoundException.class);
    }
}
