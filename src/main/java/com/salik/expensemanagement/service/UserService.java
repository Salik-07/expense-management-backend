package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.ChangeRoleRequest;
import com.salik.expensemanagement.dto.request.ChangeStatusRequest;
import com.salik.expensemanagement.dto.request.CreateUserRequest;
import com.salik.expensemanagement.dto.request.RegisterRequest;
import com.salik.expensemanagement.dto.response.PageResponse;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.exception.DuplicateEmailException;
import com.salik.expensemanagement.exception.LastAdminException;
import com.salik.expensemanagement.exception.UserHasExpensesException;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.mapper.UserMapper;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.ExpenseRepository;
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
    private final RefreshTokenService refreshTokenService;
    private final ExpenseRepository expenseRepository;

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

    /**
     * Changes a user's role (PATCH /api/admin/users/{id}/role). Unknown id → 404.
     *
     * Guard: the last active admin cannot stop being an admin → 409. Example: Ayesha is the only
     * active admin and sends { "role": "MANAGER" } for herself; that would leave nobody able to manage users.
     * With a second active admin, the change is allowed.
     *
     * The new role works on the user's very next request: JwtAuthenticationFilter loads the user,
     * with their current role, from the database on every request, so even their old token gets the new role.
     */
    public UserResponse changeRole(String id, ChangeRoleRequest request, String adminId) {
        User user = findUser(id);
        Role oldRole = user.getRole();
        Role newRole = request.role();

        if (oldRole == newRole) {
            return userMapper.toResponse(user); // nothing to change
        }
        if (oldRole == Role.ADMIN) {
            ensureNotLastActiveAdmin(user);
        }

        user.setRole(newRole);
        User saved = userRepository.save(user);
        log.info("User role changed. userId={}, from={}, to={}, adminId={}", id, oldRole, newRole, adminId);
        return userMapper.toResponse(saved);
    }

    /**
     * Deactivates or reactivates a user (PATCH /api/admin/users/{id}/status). Unknown id → 404.
     *
     * Deactivated (active = false):
     *   - they can't log in (401), and their current access token stops working on the next request,
     *     because JwtAuthenticationFilter refuses a deactivated user every time
     *   - all their refresh tokens are revoked, so even after a later reactivation they must log in again
     *   - their expenses and history stay untouched
     *
     * Guard: the last active admin can't be deactivated → 409, like in changeRole.
     */
    public UserResponse changeStatus(String id, ChangeStatusRequest request, String adminId) {
        User user = findUser(id);
        boolean active = request.active();

        if (user.isActive() == active) {
            return userMapper.toResponse(user); // already in that state: nothing to change
        }
        if (!active && user.getRole() == Role.ADMIN) {
            ensureNotLastActiveAdmin(user);
        }

        user.setActive(active);
        User saved = userRepository.save(user);

        if (active) {
            log.info("User reactivated. userId={}, adminId={}", id, adminId);
        } else {
            long revoked = refreshTokenService.revokeAllForUser(id);
            log.info("User deactivated. userId={}, adminId={}, refreshTokensRevoked={}", id, adminId, revoked);
        }
        return userMapper.toResponse(saved);
    }

    /**
     * Deletes a user for good (DELETE /api/admin/users/{id}). Unknown id → 404.
     *
     * Refused with 409 when:
     *   - the user submitted or reviewed any expense: deleting would lose who spent or approved the money,
     *     so deactivate them instead (UserHasExpensesException)
     *   - the user is the last active admin (LastAdminException)
     *
     * Their refresh tokens are deleted too. Their current access token stops working on the next request:
     * JwtAuthenticationFilter can no longer find the user, so it answers 401.
     */
    public void deleteUser(String id, String adminId) {
        User user = findUser(id);

        if (expenseRepository.existsBySubmittedByOrReviewedBy(id, id)) {
            log.warn("User delete refused: has expenses. userId={}", id);
            throw new UserHasExpensesException();
        }
        if (user.getRole() == Role.ADMIN) {
            ensureNotLastActiveAdmin(user);
        }

        long tokensDeleted = refreshTokenService.deleteAllForUser(id);
        userRepository.delete(user);
        log.info("User deleted. userId={}, role={}, adminId={}, refreshTokensDeleted={}",
                id, user.getRole(), adminId, tokensDeleted);
    }

    // ---------- Helpers ----------

    /**
     * Refuses to take away the last active admin → 409.
     * Only active admins count: a deactivated admin can't log in, so they can't manage users either.
     * If this user is a deactivated admin, they are not one of the active admins, so nothing is taken away.
     */
    private void ensureNotLastActiveAdmin(User user) {
        if (user.isActive() && userRepository.countByRoleAndActiveTrue(Role.ADMIN) <= 1) {
            log.warn("Admin change refused: last active admin. userId={}", user.getId());
            throw new LastAdminException();
        }
    }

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
