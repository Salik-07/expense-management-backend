package com.salik.expensemanagement.exception;

import com.salik.expensemanagement.model.ExpenseStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.Instant;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Checks that GlobalExceptionHandler turns each exception into the right status code and JSON.
 *
 * How it works: MockMvc "standalone" mode builds only the web layer (no full app, no MongoDB),
 * with a small fake controller below whose only job is to throw exceptions.
 * Test names follow method_condition_expectedResult.
 */
class GlobalExceptionHandlerTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    // ---------- 400 ----------

    @Test
    void handleBodyValidation_invalidFields_returns400WithFieldMessages() throws Exception {
        mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"\", \"amount\": -5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Title is required"))
                .andExpect(jsonPath("$.amount").value("Amount must be greater than zero"));
    }

    @Test
    void handleParameterValidation_monthTooLarge_returns400WithParameterMessage() throws Exception {
        mockMvc.perform(get("/test/month").param("month", "13"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.month").value("Month must be between 1 and 12"));
    }

    @Test
    void handleTypeMismatch_unknownEnumValue_returns400() throws Exception {
        mockMvc.perform(get("/test/status").param("status", "DONE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid value for parameter 'status'"));
    }

    @Test
    void handleUnreadableBody_malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON).content("{ not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed JSON or invalid field value"));
    }

    @Test
    void handleUnreadableBody_unknownEnumValue_namesTheFieldAndListsTheAllowedValues() throws Exception {
        mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"Lunch\", \"amount\": 5, \"status\": \"DONE\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status")
                        .value("Must be one of: PENDING, APPROVED, REJECTED, CANCELLED"));
    }

    @Test
    void handleUnreadableBody_textInsteadOfNumber_namesTheField() throws Exception {
        mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"Lunch\", \"amount\": \"abc\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.amount").value("Must be a number, e.g. 2500.00"));
    }

    @Test
    void handleUnreadableBody_badDate_namesTheFieldAndShowsTheFormat() throws Exception {
        mockMvc.perform(post("/test/body").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"Lunch\", \"amount\": 5, \"date\": \"10/12/2026\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.date").value("Must be a UTC date-time, e.g. 2026-12-08T09:30:00Z"));
    }

    @Test
    void handleInvalidRange_fromAfterTo_returns400() throws Exception {
        mockMvc.perform(get("/test/invalid-range"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'from' must be before or equal to 'to'"));
    }

    // ---------- 404 ----------

    @Test
    void handleNotFound_unknownExpense_returns404WithErrorShape() throws Exception {
        mockMvc.perform(get("/test/not-found"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").value("Expense not found with id e1"))
                .andExpect(jsonPath("$.path").value("/test/not-found"));
    }

    // ---------- 409 ----------

    @Test
    void handleDuplicateEmail_emailTaken_returns409() throws Exception {
        mockMvc.perform(get("/test/duplicate-email"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("An account with this email already exists"));
    }

    @Test
    void handleDuplicateKey_uniqueIndexViolation_returns409WithoutMongoDetails() throws Exception {
        mockMvc.perform(get("/test/duplicate-key"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A record with the same unique value already exists"))
                .andExpect(jsonPath("$.message").value(not(containsString("E11000"))));
    }

    @Test
    void handleInvalidTransition_approveApproved_returns409() throws Exception {
        mockMvc.perform(get("/test/invalid-transition"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cannot approve an expense with status APPROVED"));
    }

    @Test
    void handleConcurrentUpdate_versionConflict_returns409() throws Exception {
        mockMvc.perform(get("/test/concurrent-update"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    // ---------- Catch-all ----------

    @Test
    void handleUnexpected_bug_returns500WithoutInternalDetails() throws Exception {
        mockMvc.perform(get("/test/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.message").value(not(containsString("secret"))));
    }

    @Test
    void handleUnexpected_missingRequiredParameter_keepsSpringStatus400() throws Exception {
        mockMvc.perform(get("/test/month"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.path").value("/test/month"));
    }

    @Test
    void handleUnexpected_wrongHttpMethod_keepsSpringStatus405() throws Exception {
        mockMvc.perform(delete("/test/not-found"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405));
    }

    /** Fake controller used only by these tests: each endpoint throws one kind of exception. */
    @RestController
    static class ThrowingController {

        record SampleRequest(
                @NotBlank(message = "Title is required") String title,
                @NotNull @Positive(message = "Amount must be greater than zero") BigDecimal amount,
                ExpenseStatus status,
                Instant date) {
        }

        @PostMapping("/test/body")
        void body(@Valid @RequestBody SampleRequest request) {
        }

        @GetMapping("/test/month")
        void month(@RequestParam @Max(value = 12, message = "Month must be between 1 and 12") int month) {
        }

        @GetMapping("/test/status")
        void status(@RequestParam ExpenseStatus status) {
        }

        @GetMapping("/test/invalid-range")
        void invalidRange() {
            throw new InvalidDateRangeException("'from' must be before or equal to 'to'");
        }

        @GetMapping("/test/not-found")
        void notFound() {
            throw new ResourceNotFoundException("Expense", "e1");
        }

        @GetMapping("/test/duplicate-email")
        void duplicateEmail() {
            throw new DuplicateEmailException();
        }

        @GetMapping("/test/duplicate-key")
        void duplicateKey() {
            throw new DuplicateKeyException("E11000 duplicate key error collection: expense_dev.users");
        }

        @GetMapping("/test/invalid-transition")
        void invalidTransition() {
            throw new InvalidStatusTransitionException("Cannot approve an expense with status APPROVED");
        }

        @GetMapping("/test/concurrent-update")
        void concurrentUpdate() {
            throw new OptimisticLockingFailureException("Version mismatch");
        }

        @GetMapping("/test/unexpected")
        void unexpected() {
            throw new IllegalStateException("secret internal detail");
        }
    }
}
