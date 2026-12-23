package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.CreateUserRequest;
import com.salik.expensemanagement.dto.request.RegisterRequest;
import com.salik.expensemanagement.dto.response.PageResponse;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.exception.DuplicateEmailException;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.mapper.UserMapper;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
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

    /** Public registration (POST /api/auth/register): always an EMPLOYEE. */
    public UserResponse register(RegisterRequest request) {
        User saved = createAccount(request.name(), request.email(), request.password(), Role.EMPLOYEE);
        log.info("User registered. userId={}, role={}", saved.getId(), saved.getRole()); // no email, no password
        return userMapper.toResponse(saved);
    }

    // ---------- Admin: user management ----------

    /** An admin creates an account with any role (POST /api/admin/users, D2). Taken email → 409. */
    public UserResponse createUser(CreateUserRequest request, String adminId) {
        User saved = createAccount(request.name(), request.email(), request.password(), request.role());
        log.info("User created by admin. userId={}, role={}, adminId={}", saved.getId(), saved.getRole(), adminId);
        return userMapper.toResponse(saved);
    }

    /** One page of users; only those with this role if role is given, everyone if it is null. */
    public PageResponse<UserResponse> getUsers(Role role, Pageable pageable) {
        Page<User> users = role == null
                ? userRepository.findAll(pageable)
                : userRepository.findByRole(role, pageable);
        return PageResponse.from(users.map(userMapper::toResponse));
    }

    /** One user by id. Unknown id → 404. */
    public UserResponse getUser(String id) {
        return userMapper.toResponse(findUser(id));
    }

    // ---------- Helpers ----------

    /**
     * The shared part of registering and admin-created accounts: email check, password hash, save.
     * Only the role differs: EMPLOYEE for registration, the admin's choice for admin-created accounts.
     */
    private User createAccount(String name, String rawEmail, String rawPassword, Role role) {
        String email = normalizeEmail(rawEmail);

        if (userRepository.existsByEmail(email)) {
            throw new DuplicateEmailException();
        }

        User user = new User(
                null,                                       // MongoDB generates the id
                name.trim(),
                email,
                passwordEncoder.encode(rawPassword),        // BCrypt hash, e.g. "$2a$10$..."
                role,
                true,                                       // active
                Instant.now().truncatedTo(ChronoUnit.MILLIS)); // MongoDB keeps milliseconds
        return userRepository.save(user);
    }

    private User findUser(String id) {
        return userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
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
