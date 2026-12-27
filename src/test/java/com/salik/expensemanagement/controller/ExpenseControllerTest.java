package com.salik.expensemanagement.controller;

import com.salik.expensemanagement.dto.request.CreateExpenseRequest;
import com.salik.expensemanagement.dto.request.ExpenseFilter;
import com.salik.expensemanagement.dto.request.UpdateExpenseRequest;
import com.salik.expensemanagement.dto.response.ExpenseResponse;
import com.salik.expensemanagement.dto.response.PageResponse;
import com.salik.expensemanagement.exception.InvalidDateRangeException;
import com.salik.expensemanagement.exception.InvalidStatusTransitionException;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.security.CustomUserDetails;
import com.salik.expensemanagement.security.JwtService;
import com.salik.expensemanagement.security.RestAccessDeniedHandler;
import com.salik.expensemanagement.security.RestAuthenticationEntryPoint;
import com.salik.expensemanagement.security.SecurityConfig;
import com.salik.expensemanagement.service.ExpenseService;
import com.salik.expensemanagement.service.RevokedTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-layer tests for ExpenseController, with the real security setup (JWT filter + URL rules).
 *
 * ExpenseService is a mock, so these tests check the HTTP side: status codes, JSON, the Location
 * header, validation, who may call what, and what the controller passes to the service.
 * The tokens are scripted strings, like in SecurityConfigTest: no real JWTs, no MongoDB.
 */
@WebMvcTest(ExpenseController.class)
@Import({SecurityConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class})
class ExpenseControllerTest {

    private static final String ALI_TOKEN = "ali-token";
    private static final String SARA_TOKEN = "sara-token";
    private static final String ADMIN_TOKEN = "admin-token";

    private static final String VALID_BODY = """
            {
              "title": "Client Meeting Travel",
              "description": "Taxi fare for client meeting",
              "amount": 2500.00,
              "category": "TRAVEL",
              "expenseDate": "2026-12-08T09:30:00Z"
            }""";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ExpenseService expenseService;

    // Needed by SecurityConfig and the JWT filter
    @MockitoBean
    private JwtService jwtService;

    @MockitoBean
    private UserDetailsService userDetailsService;

    @MockitoBean
    private RevokedTokenService revokedTokenService;

    @BeforeEach
    void scriptTokens() {
        givenToken(ALI_TOKEN, "ali-id", "ali@example.com", Role.EMPLOYEE);
        givenToken(SARA_TOKEN, "sara-id", "manager@example.com", Role.MANAGER);
        givenToken(ADMIN_TOKEN, "admin-id", "admin@example.com", Role.ADMIN);
    }

    // ---------- POST /api/expenses ----------

    @Test
    void create_validRequest_returns201WithLocationHeaderAndPendingExpense() throws Exception {
        when(expenseService.create(any(CreateExpenseRequest.class), any(CustomUserDetails.class)))
                .thenReturn(expenseResponse("e1", "ali-id"));

        mockMvc.perform(post("/api/expenses").header("Authorization", "Bearer " + ALI_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "http://localhost/api/expenses/e1"))
                .andExpect(jsonPath("$.id").value("e1"))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.submittedBy").value("ali-id"));

        // The service gets the logged-in user from the token, not from the body
        ArgumentCaptor<CustomUserDetails> user = ArgumentCaptor.forClass(CustomUserDetails.class);
        verify(expenseService).create(any(CreateExpenseRequest.class), user.capture());
        assertThat(user.getValue().getId()).isEqualTo("ali-id");
    }

    @Test
    void create_invalidFields_returns400WithFieldMessagesAndSkipsService() throws Exception {
        String body = """
                { "title": "", "amount": 0, "expenseDate": "2099-01-01T00:00:00Z" }""";

        mockMvc.perform(post("/api/expenses").header("Authorization", "Bearer " + ALI_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Title is required"))
                .andExpect(jsonPath("$.amount").value("Amount must be greater than zero"))
                .andExpect(jsonPath("$.category").value("Category is required"))
                .andExpect(jsonPath("$.expenseDate").value("Expense date cannot be in the future"));

        verify(expenseService, never()).create(any(), any());
    }

    @Test
    void create_unknownCategory_returns400ListingTheCategories() throws Exception {
        String body = VALID_BODY.replace("TRAVEL", "PIZZA");

        mockMvc.perform(post("/api/expenses").header("Authorization", "Bearer " + ALI_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.category")
                        .value("Must be one of: TRAVEL, FOOD, ACCOMMODATION, OFFICE_SUPPLIES, TRAINING, OTHER"));
    }

    @Test
    void create_noToken_returns401() throws Exception {
        mockMvc.perform(post("/api/expenses").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isUnauthorized());

        verify(expenseService, never()).create(any(), any());
    }

    @Test
    void create_asManager_returns403() throws Exception {
        // Only employees submit expenses
        mockMvc.perform(post("/api/expenses").header("Authorization", "Bearer " + SARA_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());

        verify(expenseService, never()).create(any(), any());
    }

    // ---------- GET /api/expenses/my ----------

    @Test
    void getMyExpenses_noParameters_usesNewestFirstAnd20PerPage() throws Exception {
        when(expenseService.getMyExpenses(any(CustomUserDetails.class), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(expenseResponse("e1", "ali-id")), 0, 20, 1, 1));

        mockMvc.perform(get("/api/expenses/my").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value("e1"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.totalPages").value(1));

        Pageable pageable = capturePageable();
        assertThat(pageable.getPageNumber()).isZero();
        assertThat(pageable.getPageSize()).isEqualTo(20);
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
    }

    @Test
    void getMyExpenses_pageParameters_arePassedOnAndSizeIsCappedAt100() throws Exception {
        when(expenseService.getMyExpenses(any(CustomUserDetails.class), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 2, 100, 0, 0));

        mockMvc.perform(get("/api/expenses/my?page=2&size=5000&sort=createdAt,asc")
                        .header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isOk());

        Pageable pageable = capturePageable();
        assertThat(pageable.getPageNumber()).isEqualTo(2);
        assertThat(pageable.getPageSize()).isEqualTo(100); // max-page-size in application.properties
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "createdAt"));
    }

    @Test
    void getMyExpenses_asManager_returns403() throws Exception {
        mockMvc.perform(get("/api/expenses/my").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isForbidden());
    }

    // ---------- GET /api/expenses/{id} ----------

    @Test
    void getById_found_returns200WithTheExpense() throws Exception {
        when(expenseService.getById(eq("e1"), any(CustomUserDetails.class))).thenReturn(expenseResponse("e1", "ali-id"));

        mockMvc.perform(get("/api/expenses/e1").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("e1"))
                .andExpect(jsonPath("$.amount").value(2500.00))
                .andExpect(jsonPath("$.expenseDate").value("2026-12-08T09:30:00Z"));
    }

    @Test
    void getById_unknownId_returns404() throws Exception {
        when(expenseService.getById(eq("missing"), any(CustomUserDetails.class)))
                .thenThrow(new ResourceNotFoundException("Expense", "missing"));

        mockMvc.perform(get("/api/expenses/missing").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Expense not found with id missing"));
    }

    @Test
    void getById_anotherEmployeesExpense_returns403() throws Exception {
        when(expenseService.getById(eq("e2"), any(CustomUserDetails.class)))
                .thenThrow(new AccessDeniedException("Not the owner of this expense"));

        mockMvc.perform(get("/api/expenses/e2").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.message").value("You do not have permission to perform this action"));
    }

    @Test
    void getById_noToken_returns401() throws Exception {
        mockMvc.perform(get("/api/expenses/e1"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- PUT /api/expenses/{id} ----------

    @Test
    void update_validRequest_returns200AndPassesIdBodyAndUser() throws Exception {
        when(expenseService.update(eq("e1"), any(UpdateExpenseRequest.class), any(CustomUserDetails.class)))
                .thenReturn(expenseResponse("e1", "ali-id"));

        mockMvc.perform(put("/api/expenses/e1").header("Authorization", "Bearer " + ALI_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("e1"));

        ArgumentCaptor<UpdateExpenseRequest> body = ArgumentCaptor.forClass(UpdateExpenseRequest.class);
        ArgumentCaptor<CustomUserDetails> user = ArgumentCaptor.forClass(CustomUserDetails.class);
        verify(expenseService).update(eq("e1"), body.capture(), user.capture());
        assertThat(body.getValue().title()).isEqualTo("Client Meeting Travel");
        assertThat(user.getValue().getId()).isEqualTo("ali-id");
    }

    @Test
    void update_invalidFields_returns400AndSkipsService() throws Exception {
        String body = """
                { "title": "", "amount": -1, "category": "FOOD", "expenseDate": "2026-12-15T13:00:00Z" }""";

        mockMvc.perform(put("/api/expenses/e1").header("Authorization", "Bearer " + ALI_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Title is required"))
                .andExpect(jsonPath("$.amount").value("Amount must be greater than zero"));

        verify(expenseService, never()).update(any(), any(), any());
    }

    @Test
    void update_notPending_returns409() throws Exception {
        when(expenseService.update(eq("e1"), any(UpdateExpenseRequest.class), any(CustomUserDetails.class)))
                .thenThrow(new InvalidStatusTransitionException("Cannot update an expense with status APPROVED"));

        mockMvc.perform(put("/api/expenses/e1").header("Authorization", "Bearer " + ALI_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Cannot update an expense with status APPROVED"));
    }

    @Test
    void update_notTheOwner_returns403() throws Exception {
        when(expenseService.update(eq("e2"), any(UpdateExpenseRequest.class), any(CustomUserDetails.class)))
                .thenThrow(new AccessDeniedException("Not the owner of this expense"));

        mockMvc.perform(put("/api/expenses/e2").header("Authorization", "Bearer " + ALI_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You do not have permission to perform this action"));
    }

    @Test
    void update_asManager_returns403BeforeReachingTheService() throws Exception {
        mockMvc.perform(put("/api/expenses/e1").header("Authorization", "Bearer " + SARA_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isForbidden());

        verify(expenseService, never()).update(any(), any(), any());
    }

    // ---------- PATCH /api/expenses/{id}/cancel ----------

    @Test
    void cancel_owner_returns200WithCancelledExpense() throws Exception {
        ExpenseResponse cancelled = new ExpenseResponse("e1", "Taxi to Airport", null, new BigDecimal("1200.00"),
                ExpenseCategory.TRAVEL, Instant.parse("2026-12-15T13:00:00Z"), ExpenseStatus.CANCELLED, "ali-id",
                null, null, Instant.parse("2026-12-15T16:00:00Z"), null);
        when(expenseService.cancel(eq("e1"), any(CustomUserDetails.class))).thenReturn(cancelled);

        // No body needed
        mockMvc.perform(patch("/api/expenses/e1/cancel").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void cancel_notPending_returns409() throws Exception {
        when(expenseService.cancel(eq("e1"), any(CustomUserDetails.class)))
                .thenThrow(new InvalidStatusTransitionException("Cannot cancel an expense with status CANCELLED"));

        mockMvc.perform(patch("/api/expenses/e1/cancel").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cannot cancel an expense with status CANCELLED"));
    }

    @Test
    void cancel_notTheOwner_returns403() throws Exception {
        when(expenseService.cancel(eq("e2"), any(CustomUserDetails.class)))
                .thenThrow(new AccessDeniedException("Not the owner of this expense"));

        mockMvc.perform(patch("/api/expenses/e2/cancel").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isForbidden());
    }

    @Test
    void cancel_asManagerOrWithoutToken_isRefusedBeforeReachingTheService() throws Exception {
        mockMvc.perform(patch("/api/expenses/e1/cancel").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isForbidden());
        mockMvc.perform(patch("/api/expenses/e1/cancel"))
                .andExpect(status().isUnauthorized());

        verify(expenseService, never()).cancel(any(), any());
    }

    // ---------- GET /api/expenses (search) ----------

    @Test
    void search_noParameters_passesAnEmptyFilterAndNewestExpenseDateFirst() throws Exception {
        when(expenseService.search(any(ExpenseFilter.class), any(CustomUserDetails.class), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(expenseResponse("e1", "ali-id")), 0, 20, 1, 1));

        mockMvc.perform(get("/api/expenses").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value("e1"))
                .andExpect(jsonPath("$.totalElements").value(1));

        ArgumentCaptor<ExpenseFilter> filter = ArgumentCaptor.forClass(ExpenseFilter.class);
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(expenseService).search(filter.capture(), any(CustomUserDetails.class), pageable.capture());
        assertThat(filter.getValue()).isEqualTo(new ExpenseFilter(null, null, null, null, null, null));
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "expenseDate"));
    }

    @Test
    void search_everyParameter_isConvertedIntoTheFilter() throws Exception {
        when(expenseService.search(any(ExpenseFilter.class), any(CustomUserDetails.class), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/expenses").header("Authorization", "Bearer " + SARA_TOKEN)
                        .param("status", "APPROVED").param("category", "TRAVEL")
                        .param("from", "2026-12-01T00:00:00Z").param("to", "2026-12-31T23:59:59Z")
                        .param("minAmount", "1000").param("maxAmount", "10000.50"))
                .andExpect(status().isOk());

        ArgumentCaptor<ExpenseFilter> filter = ArgumentCaptor.forClass(ExpenseFilter.class);
        verify(expenseService).search(filter.capture(), any(CustomUserDetails.class), any(Pageable.class));
        assertThat(filter.getValue()).isEqualTo(new ExpenseFilter(ExpenseStatus.APPROVED, ExpenseCategory.TRAVEL,
                Instant.parse("2026-12-01T00:00:00Z"), Instant.parse("2026-12-31T23:59:59Z"),
                new BigDecimal("1000"), new BigDecimal("10000.50")));
    }

    @Test
    void search_asEmployee_isAllowedAndPassesTheEmployee() throws Exception {
        when(expenseService.search(any(ExpenseFilter.class), any(CustomUserDetails.class), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/expenses").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isOk());

        // The service limits employees to their own expenses (tested in ExpenseServiceTest)
        ArgumentCaptor<CustomUserDetails> user = ArgumentCaptor.forClass(CustomUserDetails.class);
        verify(expenseService).search(any(ExpenseFilter.class), user.capture(), any(Pageable.class));
        assertThat(user.getValue().getId()).isEqualTo("ali-id");
    }

    @Test
    void search_badValues_return400SayingWhatIsExpectedAndSkipService() throws Exception {
        mockMvc.perform(get("/api/expenses?status=DONE").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value("Must be one of: PENDING, APPROVED, REJECTED, CANCELLED"));
        mockMvc.perform(get("/api/expenses?from=yesterday").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.from").value("Must be a UTC date-time, e.g. 2026-12-08T09:30:00Z"));
        mockMvc.perform(get("/api/expenses?minAmount=abc").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.minAmount").value("Must be a number, e.g. 2500.00"));

        verify(expenseService, never()).search(any(), any(), any());
    }

    @Test
    void search_invalidRange_returns400() throws Exception {
        when(expenseService.search(any(ExpenseFilter.class), any(CustomUserDetails.class), any(Pageable.class)))
                .thenThrow(new InvalidDateRangeException("'from' must be before or equal to 'to'"));

        mockMvc.perform(get("/api/expenses?from=2026-12-31T00:00:00Z&to=2026-12-01T00:00:00Z")
                        .header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("'from' must be before or equal to 'to'"));
    }

    @Test
    void search_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/expenses"))
                .andExpect(status().isUnauthorized());
    }

    // ---------- GET /api/expenses/pending ----------

    @Test
    void getPending_noParameters_usesOldestFirstAnd20PerPage() throws Exception {
        when(expenseService.getPendingExpenses(any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(expenseResponse("e1", "ali-id")), 0, 20, 1, 1));

        mockMvc.perform(get("/api/expenses/pending").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value("e1"))
                .andExpect(jsonPath("$.content[0].status").value("PENDING"))
                .andExpect(jsonPath("$.totalElements").value(1));

        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(expenseService).getPendingExpenses(pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(20);
        assertThat(pageable.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "createdAt"));
    }

    @Test
    void getPending_asAdmin_returns200() throws Exception {
        when(expenseService.getPendingExpenses(any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/expenses/pending").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isOk());
    }

    @Test
    void getPending_asEmployee_returns403() throws Exception {
        mockMvc.perform(get("/api/expenses/pending").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isForbidden());

        verify(expenseService, never()).getPendingExpenses(any());
    }

    // ---------- PATCH /api/expenses/{id}/approve ----------

    @Test
    void approve_asManager_returns200WithApprovedExpenseAndPassesTheReviewer() throws Exception {
        when(expenseService.approve(eq("e1"), any(CustomUserDetails.class)))
                .thenReturn(reviewedResponse(ExpenseStatus.APPROVED, null));

        // No body needed
        mockMvc.perform(patch("/api/expenses/e1/approve").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.reviewedBy").value("sara-id"))
                .andExpect(jsonPath("$.reviewedAt").value("2026-12-10T10:00:00Z"));

        ArgumentCaptor<CustomUserDetails> reviewer = ArgumentCaptor.forClass(CustomUserDetails.class);
        verify(expenseService).approve(eq("e1"), reviewer.capture());
        assertThat(reviewer.getValue().getId()).isEqualTo("sara-id");
    }

    @Test
    void approve_asEmployee_returns403BeforeReachingTheService() throws Exception {
        mockMvc.perform(patch("/api/expenses/e1/approve").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        verify(expenseService, never()).approve(any(), any());
    }

    @Test
    void approve_withoutToken_returns401() throws Exception {
        mockMvc.perform(patch("/api/expenses/e1/approve"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void approve_twice_returns409() throws Exception {
        when(expenseService.approve(eq("e1"), any(CustomUserDetails.class)))
                .thenThrow(new InvalidStatusTransitionException("Cannot approve an expense with status APPROVED"));

        mockMvc.perform(patch("/api/expenses/e1/approve").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cannot approve an expense with status APPROVED"));
    }

    @Test
    void approve_ownExpense_returns403() throws Exception {
        when(expenseService.approve(eq("e1"), any(CustomUserDetails.class)))
                .thenThrow(new AccessDeniedException("You cannot review your own expense"));

        mockMvc.perform(patch("/api/expenses/e1/approve").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You do not have permission to perform this action"));
    }

    @Test
    void approve_anotherReviewerSavedFirst_returns409() throws Exception {
        when(expenseService.approve(eq("e1"), any(CustomUserDetails.class)))
                .thenThrow(new OptimisticLockingFailureException("Version mismatch"));

        mockMvc.perform(patch("/api/expenses/e1/approve").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This record was changed by someone else. Reload it and try again"));
    }

    @Test
    void approve_unknownId_returns404() throws Exception {
        when(expenseService.approve(eq("missing"), any(CustomUserDetails.class)))
                .thenThrow(new ResourceNotFoundException("Expense", "missing"));

        mockMvc.perform(patch("/api/expenses/missing/approve").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isNotFound());
    }

    // ---------- PATCH /api/expenses/{id}/reject ----------

    @Test
    void reject_withReason_returns200AndPassesTheTrimmedReason() throws Exception {
        when(expenseService.reject(eq("e1"), any(), any(CustomUserDetails.class)))
                .thenReturn(reviewedResponse(ExpenseStatus.REJECTED, "Receipt is missing"));

        mockMvc.perform(patch("/api/expenses/e1/reject").header("Authorization", "Bearer " + SARA_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"reason\": \"  Receipt is missing  \" }"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Receipt is missing"));

        verify(expenseService).reject(eq("e1"), eq("Receipt is missing"), any(CustomUserDetails.class));
    }

    @Test
    void reject_missingOrBlankReason_returns400AndSkipsService() throws Exception {
        for (String body : new String[]{"{}", "{ \"reason\": \"   \" }"}) {
            mockMvc.perform(patch("/api/expenses/e1/reject").header("Authorization", "Bearer " + SARA_TOKEN)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.reason").value("Rejection reason is required"));
        }

        verify(expenseService, never()).reject(any(), any(), any());
    }

    @Test
    void reject_notPending_returns409() throws Exception {
        when(expenseService.reject(eq("e1"), any(), any(CustomUserDetails.class)))
                .thenThrow(new InvalidStatusTransitionException("Cannot reject an expense with status APPROVED"));

        mockMvc.perform(patch("/api/expenses/e1/reject").header("Authorization", "Bearer " + SARA_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"reason\": \"Too late\" }"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Cannot reject an expense with status APPROVED"));
    }

    @Test
    void reject_asEmployee_returns403BeforeReachingTheService() throws Exception {
        mockMvc.perform(patch("/api/expenses/e1/reject").header("Authorization", "Bearer " + ALI_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{ \"reason\": \"No\" }"))
                .andExpect(status().isForbidden());

        verify(expenseService, never()).reject(any(), any(), any());
    }

    // ---------- DELETE /api/expenses/{id} ----------

    @Test
    void delete_asAdmin_returns204WithNoBodyAndPassesTheIdAndTheAdmin() throws Exception {
        mockMvc.perform(delete("/api/expenses/e1").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        ArgumentCaptor<CustomUserDetails> admin = ArgumentCaptor.forClass(CustomUserDetails.class);
        verify(expenseService).delete(eq("e1"), admin.capture());
        assertThat(admin.getValue().getId()).isEqualTo("admin-id");
    }

    @Test
    void delete_unknownId_returns404() throws Exception {
        doThrow(new ResourceNotFoundException("Expense", "missing"))
                .when(expenseService).delete(eq("missing"), any(CustomUserDetails.class));

        mockMvc.perform(delete("/api/expenses/missing").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Expense not found with id missing"));
    }

    @Test
    void delete_changedBySomeoneElse_returns409() throws Exception {
        doThrow(new OptimisticLockingFailureException("Version mismatch"))
                .when(expenseService).delete(eq("e1"), any(CustomUserDetails.class));

        mockMvc.perform(delete("/api/expenses/e1").header("Authorization", "Bearer " + ADMIN_TOKEN))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This record was changed by someone else. Reload it and try again"));
    }

    @Test
    void delete_asManagerOrEmployee_returns403BeforeReachingTheService() throws Exception {
        mockMvc.perform(delete("/api/expenses/e1").header("Authorization", "Bearer " + SARA_TOKEN))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("You do not have permission to perform this action"));
        // Even the owner may not delete their own expense: they cancel it instead.
        mockMvc.perform(delete("/api/expenses/e1").header("Authorization", "Bearer " + ALI_TOKEN))
                .andExpect(status().isForbidden());

        verify(expenseService, never()).delete(any(), any());
    }

    @Test
    void delete_withoutToken_returns401() throws Exception {
        mockMvc.perform(delete("/api/expenses/e1"))
                .andExpect(status().isUnauthorized());

        verify(expenseService, never()).delete(any(), any());
    }

    // ---------- helpers ----------

    /** Scripts the JWT filter's mocks so "Bearer <token>" belongs to this user. */
    private void givenToken(String token, String id, String email, Role role) {
        when(jwtService.extractEmail(token)).thenReturn(email);
        when(userDetailsService.loadUserByUsername(email)).thenReturn(new CustomUserDetails(
                new User(id, "Test User", email, "$2a$10$hash", role, true, Instant.now())));
    }

    private Pageable capturePageable() {
        ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(expenseService).getMyExpenses(any(CustomUserDetails.class), pageable.capture());
        return pageable.getValue();
    }

    /** Ali's expense after Sara reviewed it. */
    private static ExpenseResponse reviewedResponse(ExpenseStatus status, String rejectionReason) {
        return new ExpenseResponse("e1", "Client Meeting Travel", "Taxi fare for client meeting",
                new BigDecimal("2500.00"), ExpenseCategory.TRAVEL, Instant.parse("2026-12-08T09:30:00Z"),
                status, "ali-id", "sara-id", Instant.parse("2026-12-10T10:00:00Z"),
                Instant.parse("2026-12-09T08:00:00Z"), rejectionReason);
    }

    private static ExpenseResponse expenseResponse(String id, String submittedBy) {
        return new ExpenseResponse(id, "Client Meeting Travel", "Taxi fare for client meeting",
                new BigDecimal("2500.00"), ExpenseCategory.TRAVEL, Instant.parse("2026-12-08T09:30:00Z"),
                ExpenseStatus.PENDING, submittedBy, null, null, Instant.parse("2026-12-09T08:00:00Z"), null);
    }
}
