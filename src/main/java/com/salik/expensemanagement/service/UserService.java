package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.RegisterRequest;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.exception.DuplicateEmailException;
import com.salik.expensemanagement.mapper.UserMapper;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Locale;

/**
 * Business rules for users. The only class (besides other services) that talks to UserRepository.
 *
 * @RequiredArgsConstructor (Lombok) writes a constructor for the final fields below,
 * so Spring injects them through it: constructor injection, no @Autowired on fields.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;

    public UserResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw new DuplicateEmailException();
        }

        User user = new User(
                null,                                       // MongoDB generates the id
                request.name().trim(),
                email,
                passwordEncoder.encode(request.password()),    // BCrypt hash, e.g. "$2a$10$..."
                Role.EMPLOYEE,
                true,                                    // active
                Instant.now());

        User saved = userRepository.save(user);
        log.info("User registered. userId={}, role={}", saved.getId(), saved.getRole()); // no email, no password
        return userMapper.toResponse(saved);
    }

    /** Trimmed and lower-cased.
     * Locale.ROOT in normalizeEmail: lower-casing depends on the computer's language.
     * In Turkish, "I".toLowerCase() gives "ı", a dotless i, which would break
     * email matching. Locale.ROOT gives the same result everywhere.
     */
    public static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
