package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.request.ChangeRoleRequest;
import com.salik.expensemanagement.dto.request.ChangeStatusRequest;
import com.salik.expensemanagement.dto.request.CreateUserRequest;
import com.salik.expensemanagement.dto.response.PageResponse;
import com.salik.expensemanagement.dto.response.UserResponse;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.SortDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/**
 * Admin user management. Only ADMIN may call these: the "/api/admin/**" rule in SecurityConfig.
 * The brief only says "Admins can manage users"; these endpoints are the guide's minimal set.
 */
@Tag(name = "Users (admin)", description = "Manage users: admin only")
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final UserService userService;

    /**
     * GET /api/admin/users?role=MANAGER&page=0&size=20 → 200 with one page of users, newest first by default.
     * role is optional: without it, every user. ?role=BOSS → 400 "Must be one of: EMPLOYEE, MANAGER, ADMIN".
     */
    @Operation(summary = "List users, newest first; the role filter is optional")
    @GetMapping
    public ResponseEntity<PageResponse<UserResponse>> getUsers(
            @RequestParam(required = false) Role role,
            @ParameterObject @SortDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return ResponseEntity.ok(userService.getUsers(role, pageable));
    }

    /** GET /api/admin/users/{id} → 200 with the user. Unknown id → 404. */
    @Operation(summary = "One user")
    @GetMapping("/{id}")
    public ResponseEntity<UserResponse> getUser(@PathVariable String id) {
        return ResponseEntity.ok(userService.getUser(id));
    }

    /**
     * POST /api/admin/users → 201 CREATED with the new user, any role.
     * Invalid fields → 400 (field map); email already taken → 409.
     * The Location header holds the new user's URL, e.g. http://localhost:8080/api/admin/users/6759a1f2...
     */
    @Operation(summary = "Create a user with any role")
    @PostMapping
    public ResponseEntity<UserResponse> createUser(@Valid @RequestBody CreateUserRequest request,
                                                   @AuthenticationPrincipal CustomUserDetails admin) {
        UserResponse created = userService.createUser(request, admin.getId());

        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }

    /**
     * PATCH /api/admin/users/{id}/role with { "role": "MANAGER" } → 200 with the updated user.
     * Missing or unknown role → 400; unknown id → 404; would remove the last active admin → 409.
     */
    @Operation(summary = "Change a user's role")
    @PatchMapping("/{id}/role")
    public ResponseEntity<UserResponse> changeRole(@PathVariable String id,
                                                   @Valid @RequestBody ChangeRoleRequest request,
                                                   @AuthenticationPrincipal CustomUserDetails admin) {
        return ResponseEntity.ok(userService.changeRole(id, request, admin.getId()));
    }

    /**
     * PATCH /api/admin/users/{id}/status with { "active": false } (deactivate) or { "active": true } (reactivate)
     * → 200 with the updated user. Missing "active" → 400; unknown id → 404; the last active admin → 409.
     */
    @Operation(summary = "Deactivate or reactivate a user")
    @PatchMapping("/{id}/status")
    public ResponseEntity<UserResponse> changeStatus(@PathVariable String id,
                                                     @Valid @RequestBody ChangeStatusRequest request,
                                                     @AuthenticationPrincipal CustomUserDetails admin) {
        return ResponseEntity.ok(userService.changeStatus(id, request, admin.getId()));
    }

    /**
     * DELETE /api/admin/users/{id} → 204 NO CONTENT (deleted; there is nothing to send back).
     * Unknown id → 404; the user submitted or reviewed expenses → 409; the last active admin → 409.
     */
    @Operation(summary = "Delete a user who has no expense history")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteUser(@PathVariable String id,
                                           @AuthenticationPrincipal CustomUserDetails admin) {
        userService.deleteUser(id, admin.getId());
        return ResponseEntity.noContent().build();
    }
}
