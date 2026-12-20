package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.request.CreateExpenseRequest;
import com.salik.expensemanagement.dto.response.ExpenseResponse;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.service.ExpenseService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;

/**
 * Expense endpoints. Who may call each one is decided by the URL rules in SecurityConfig
 * (e.g. only EMPLOYEE may POST /api/expenses); rules about a specific expense live in ExpenseService.
 *
 * The @AuthenticationPrincipal parameter is the logged-in user that JwtAuthenticationFilter put
 * in the SecurityContext.
 */
@RestController
@RequestMapping("/api/expenses")
@RequiredArgsConstructor
public class ExpenseController {

    private final ExpenseService expenseService;

    /**
     * POST /api/expenses → 201 CREATED with the new expense (status PENDING).
     * Invalid fields → 400 (field map); no token → 401; not an EMPLOYEE → 403.
     *
     * The Location header holds the new expense's URL, e.g. Location: http://localhost:8080/api/expenses/6759b3c4...
     * This is the REST convention for 201: "it was created, and here is where to find it".
     */
    @PostMapping
    public ResponseEntity<ExpenseResponse> create(@Valid @RequestBody CreateExpenseRequest request,
                                                  @AuthenticationPrincipal CustomUserDetails user) {
        ExpenseResponse created = expenseService.create(request, user);

        // The current URL (/api/expenses) + "/{id}"
        URI location = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(created.id())
                .toUri();
        return ResponseEntity.created(location).body(created);
    }
}
