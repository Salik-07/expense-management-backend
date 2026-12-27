package com.salik.expensemanagement.service;

import com.salik.expensemanagement.dto.request.CreateExpenseRequest;
import com.salik.expensemanagement.dto.request.ExpenseFilter;
import com.salik.expensemanagement.dto.request.UpdateExpenseRequest;
import com.salik.expensemanagement.dto.response.ExpenseResponse;
import com.salik.expensemanagement.dto.response.PageResponse;
import com.salik.expensemanagement.exception.InvalidDateRangeException;
import com.salik.expensemanagement.exception.InvalidStatusTransitionException;
import com.salik.expensemanagement.exception.ResourceNotFoundException;
import com.salik.expensemanagement.mapper.ExpenseMapper;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import com.salik.expensemanagement.model.Role;
import com.salik.expensemanagement.model.User;
import com.salik.expensemanagement.repository.ExpenseRepository;
import com.salik.expensemanagement.security.CustomUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for ExpenseService: the repository is a mock, the mapper is the real one (it only copies fields).
 */
@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    private static final CustomUserDetails ALI = user("ali-id", Role.EMPLOYEE);
    private static final CustomUserDetails BOB = user("bob-id", Role.EMPLOYEE);
    private static final CustomUserDetails SARA = user("sara-id", Role.MANAGER);
    private static final CustomUserDetails ADMIN = user("admin-id", Role.ADMIN);

    @Mock
    private ExpenseRepository expenseRepository;

    private ExpenseService expenseService;

    @BeforeEach
    void setUp() {
        expenseService = new ExpenseService(expenseRepository, new ExpenseMapper());
    }

    // ---------- create ----------

    @Test
    void create_savesPendingExpenseOwnedByTheLoggedInUser() {
        when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> {
            Expense expense = invocation.getArgument(0);
            expense.setId("e1"); // MongoDB generates the id on save
            return expense;
        });
        CreateExpenseRequest request = new CreateExpenseRequest("Client Meeting Travel", "Taxi fare",
                new BigDecimal("2500.00"), ExpenseCategory.TRAVEL, Instant.parse("2026-12-08T09:30:00Z"));

        ExpenseResponse response = expenseService.create(request, ALI);

        ArgumentCaptor<Expense> saved = ArgumentCaptor.forClass(Expense.class);
        verify(expenseRepository).save(saved.capture());
        Expense expense = saved.getValue();

        // The employee's fields come from the request...
        assertThat(expense.getTitle()).isEqualTo("Client Meeting Travel");
        assertThat(expense.getAmount()).isEqualByComparingTo("2500.00");
        assertThat(expense.getCategory()).isEqualTo(ExpenseCategory.TRAVEL);
        assertThat(expense.getExpenseDate()).isEqualTo(Instant.parse("2026-12-08T09:30:00Z"));
        // ...the system fields are set by the service
        assertThat(expense.getStatus()).isEqualTo(ExpenseStatus.PENDING);
        assertThat(expense.getSubmittedBy()).isEqualTo("ali-id");
        assertThat(expense.getCreatedAt()).isCloseTo(Instant.now(), within(Duration.ofSeconds(5)));
        assertThat(expense.getReviewedBy()).isNull();

        assertThat(response.id()).isEqualTo("e1");
        assertThat(response.status()).isEqualTo(ExpenseStatus.PENDING);
    }

    // ---------- my expenses ----------

    @Test
    void getMyExpenses_asksForTheUsersOwnExpensesAndReturnsThePage() {
        Pageable pageable = PageRequest.of(1, 2, Sort.by(Sort.Direction.DESC, "createdAt"));
        when(expenseRepository.findBySubmittedBy("ali-id", pageable))
                .thenReturn(new PageImpl<>(List.of(expense("e3", "ali-id"), expense("e2", "ali-id")), pageable, 5));

        PageResponse<ExpenseResponse> page = expenseService.getMyExpenses(ALI, pageable);

        assertThat(page.content()).extracting(ExpenseResponse::id).containsExactly("e3", "e2");
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(2);
        assertThat(page.totalElements()).isEqualTo(5);
        assertThat(page.totalPages()).isEqualTo(3);
    }

    // ---------- get by id ----------

    @Test
    void getById_owner_returnsTheExpense() {
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id")));

        assertThat(expenseService.getById("e1", ALI).id()).isEqualTo("e1");
    }

    @Test
    void getById_managerOrAdmin_canViewAnyEmployeesExpense() {
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id")));

        assertThat(expenseService.getById("e1", SARA).id()).isEqualTo("e1");
        assertThat(expenseService.getById("e1", ADMIN).id()).isEqualTo("e1");
    }

    @Test
    void getById_anotherEmployeesExpense_throwsAccessDenied() {
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id")));

        assertThatThrownBy(() -> expenseService.getById("e1", BOB))
                .isInstanceOf(AccessDeniedException.class); // → 403
    }

    @Test
    void getById_unknownId_throwsNotFound() {
        when(expenseRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.getById("missing", ALI))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Expense not found with id missing");
    }

    // ---------- update ----------

    private static final UpdateExpenseRequest UPDATE = new UpdateExpenseRequest("Team Lunch with client",
            "Added the client", new BigDecimal("2400.00"), ExpenseCategory.FOOD, Instant.parse("2026-12-14T13:00:00Z"));

    @Test
    void update_ownerAndPending_changesOnlyTheEditableFields() {
        Expense stored = expense("e1", "ali-id");
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(stored));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ExpenseResponse response = expenseService.update("e1", UPDATE, ALI);

        // The five editable fields have the new values...
        assertThat(response.title()).isEqualTo("Team Lunch with client");
        assertThat(response.description()).isEqualTo("Added the client");
        assertThat(response.amount()).isEqualByComparingTo("2400.00");
        assertThat(response.expenseDate()).isEqualTo(Instant.parse("2026-12-14T13:00:00Z"));
        // ...everything else is unchanged
        assertThat(response.status()).isEqualTo(ExpenseStatus.PENDING);
        assertThat(response.submittedBy()).isEqualTo("ali-id");
        assertThat(response.createdAt()).isEqualTo(Instant.parse("2026-12-15T16:00:00Z"));
        verify(expenseRepository).save(stored);
    }

    @Test
    void update_notTheOwner_throwsAccessDeniedAndSavesNothing() {
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id")));

        assertThatThrownBy(() -> expenseService.update("e1", UPDATE, BOB))
                .isInstanceOf(AccessDeniedException.class); // → 403
        assertThatThrownBy(() -> expenseService.update("e1", UPDATE, SARA))
                .isInstanceOf(AccessDeniedException.class); // managers don't edit employees' expenses
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void update_notPending_throwsInvalidStatusTransitionAndSavesNothing() {
        for (ExpenseStatus status : new ExpenseStatus[]{ExpenseStatus.APPROVED, ExpenseStatus.REJECTED,
                ExpenseStatus.CANCELLED}) {
            when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id", status)));

            assertThatThrownBy(() -> expenseService.update("e1", UPDATE, ALI))
                    .isInstanceOf(InvalidStatusTransitionException.class) // → 409
                    .hasMessage("Cannot update an expense with status " + status);
        }
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void update_strangerOnApprovedExpense_getsAccessDeniedNotTheStatus() {
        // The owner check runs first, so a stranger learns nothing about the expense's status
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id", ExpenseStatus.APPROVED)));

        assertThatThrownBy(() -> expenseService.update("e1", UPDATE, BOB))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void update_unknownId_throwsNotFound() {
        when(expenseRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.update("missing", UPDATE, ALI))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    // ---------- cancel ----------

    @Test
    void cancel_ownerAndPending_setsCancelledAndKeepsTheExpense() {
        Expense stored = expense("e1", "ali-id");
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(stored));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ExpenseResponse response = expenseService.cancel("e1", ALI);

        assertThat(response.status()).isEqualTo(ExpenseStatus.CANCELLED);
        assertThat(response.title()).isEqualTo("Team Lunch"); // the rest is unchanged
        verify(expenseRepository).save(stored);               // saved, not deleted
        verify(expenseRepository, never()).delete(any());
    }

    @Test
    void cancel_notTheOwner_throwsAccessDeniedAndSavesNothing() {
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id")));

        assertThatThrownBy(() -> expenseService.cancel("e1", BOB)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> expenseService.cancel("e1", SARA)).isInstanceOf(AccessDeniedException.class);
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void cancel_notPending_throwsInvalidStatusTransition() {
        for (ExpenseStatus status : new ExpenseStatus[]{ExpenseStatus.APPROVED, ExpenseStatus.REJECTED,
                ExpenseStatus.CANCELLED}) {
            when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id", status)));

            assertThatThrownBy(() -> expenseService.cancel("e1", ALI))
                    .isInstanceOf(InvalidStatusTransitionException.class)
                    .hasMessage("Cannot cancel an expense with status " + status);
        }
        verify(expenseRepository, never()).save(any());
    }

    // ---------- pending queue ----------

    @Test
    void getPendingExpenses_asksForPendingOnlyAndReturnsThePage() {
        Pageable pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.ASC, "createdAt"));
        when(expenseRepository.findByStatus(ExpenseStatus.PENDING, pageable))
                .thenReturn(new PageImpl<>(List.of(expense("e1", "ali-id"), expense("e2", "bob-id")), pageable, 2));

        PageResponse<ExpenseResponse> page = expenseService.getPendingExpenses(pageable);

        // Every employee's pending expenses (there are no teams), in the order the repository returned them
        assertThat(page.content()).extracting(ExpenseResponse::id).containsExactly("e1", "e2");
        assertThat(page.totalElements()).isEqualTo(2);
    }

    // ---------- approve ----------

    @Test
    void approve_pending_setsApprovedAndRecordsTheReviewer() {
        Expense stored = expense("e1", "ali-id");
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(stored));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ExpenseResponse response = expenseService.approve("e1", SARA);

        assertThat(response.status()).isEqualTo(ExpenseStatus.APPROVED);
        assertThat(response.reviewedBy()).isEqualTo("sara-id");
        assertThat(response.reviewedAt()).isCloseTo(Instant.now(), within(Duration.ofSeconds(5)));
        assertThat(response.rejectionReason()).isNull();
        assertThat(response.submittedBy()).isEqualTo("ali-id"); // the owner doesn't change
        verify(expenseRepository).save(stored);
    }

    @Test
    void approve_asAdmin_isAllowedToo() {
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id")));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));

        assertThat(expenseService.approve("e1", ADMIN).reviewedBy()).isEqualTo("admin-id");
    }

    @Test
    void approve_twice_secondCallThrowsInvalidStatusTransition() {
        Expense stored = expense("e1", "ali-id"); // the same object comes back from findById both times
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(stored));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));

        expenseService.approve("e1", SARA);

        assertThatThrownBy(() -> expenseService.approve("e1", SARA))
                .isInstanceOf(InvalidStatusTransitionException.class) // → 409
                .hasMessage("Cannot approve an expense with status APPROVED");
        verify(expenseRepository).save(stored); // only once
    }

    @Test
    void approve_notPending_throwsInvalidStatusTransitionAndSavesNothing() {
        for (ExpenseStatus status : new ExpenseStatus[]{ExpenseStatus.REJECTED, ExpenseStatus.CANCELLED}) {
            when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id", status)));

            assertThatThrownBy(() -> expenseService.approve("e1", SARA))
                    .isInstanceOf(InvalidStatusTransitionException.class)
                    .hasMessage("Cannot approve an expense with status " + status);
        }
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void approve_ownExpense_throwsAccessDeniedAndSavesNothing() {
        // Sara submitted it before she was promoted to manager (no self-approval)
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "sara-id")));

        assertThatThrownBy(() -> expenseService.approve("e1", SARA))
                .isInstanceOf(AccessDeniedException.class) // → 403
                .hasMessage("You cannot review your own expense");
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void approve_unknownId_throwsNotFound() {
        when(expenseRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.approve("missing", SARA))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void approve_anotherReviewerSavedFirst_letsTheOptimisticLockingFailureThrough() {
        // Both managers read the expense while it was PENDING; the other one saved first, so our save
        // finds a newer version and fails. The exception must reach GlobalExceptionHandler (→ 409).
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id")));
        when(expenseRepository.save(any(Expense.class)))
                .thenThrow(new OptimisticLockingFailureException("Version mismatch"));

        assertThatThrownBy(() -> expenseService.approve("e1", SARA))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    // ---------- reject ----------

    @Test
    void reject_pending_setsRejectedWithTheReasonAndRecordsTheReviewer() {
        Expense stored = expense("e1", "ali-id");
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(stored));
        when(expenseRepository.save(any(Expense.class))).thenAnswer(invocation -> invocation.getArgument(0));

        ExpenseResponse response = expenseService.reject("e1", "Receipt is missing", SARA);

        assertThat(response.status()).isEqualTo(ExpenseStatus.REJECTED);
        assertThat(response.rejectionReason()).isEqualTo("Receipt is missing");
        assertThat(response.reviewedBy()).isEqualTo("sara-id");
        assertThat(response.reviewedAt()).isCloseTo(Instant.now(), within(Duration.ofSeconds(5)));
        verify(expenseRepository).save(stored);
    }

    @Test
    void reject_notPending_throwsInvalidStatusTransitionAndSavesNothing() {
        for (ExpenseStatus status : new ExpenseStatus[]{ExpenseStatus.APPROVED, ExpenseStatus.REJECTED,
                ExpenseStatus.CANCELLED}) {
            when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "ali-id", status)));

            assertThatThrownBy(() -> expenseService.reject("e1", "Too late", SARA))
                    .isInstanceOf(InvalidStatusTransitionException.class)
                    .hasMessage("Cannot reject an expense with status " + status);
        }
        verify(expenseRepository, never()).save(any());
    }

    @Test
    void reject_ownExpense_throwsAccessDeniedAndSavesNothing() {
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(expense("e1", "sara-id")));

        assertThatThrownBy(() -> expenseService.reject("e1", "Not needed", SARA))
                .isInstanceOf(AccessDeniedException.class);
        verify(expenseRepository, never()).save(any());
    }

    // ---------- delete ----------

    @Test
    void delete_anyStatus_deletesTheExpense() {
        // An admin may delete an expense whatever its status, e.g. a duplicate that was already approved.
        for (ExpenseStatus status : ExpenseStatus.values()) {
            Expense stored = expense("e1", "ali-id", status);
            when(expenseRepository.findById("e1")).thenReturn(Optional.of(stored));

            expenseService.delete("e1", ADMIN);

            verify(expenseRepository).delete(stored); // the expense it read, so the version check applies
        }
        verify(expenseRepository, never()).save(any()); // a real delete, not a status change
    }

    @Test
    void delete_unknownId_throwsNotFoundAndDeletesNothing() {
        when(expenseRepository.findById("missing")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> expenseService.delete("missing", ADMIN))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Expense not found with id missing");
        verify(expenseRepository, never()).delete(any());
    }

    @Test
    void delete_aManagerSavedItFirst_letsTheOptimisticLockingFailureThrough() {
        // The admin read the expense while it was PENDING; a manager approved it in the meantime,
        // so the delete finds a newer version and fails. The exception must reach GlobalExceptionHandler (→ 409).
        Expense stored = expense("e1", "ali-id");
        when(expenseRepository.findById("e1")).thenReturn(Optional.of(stored));
        doThrow(new OptimisticLockingFailureException("Version mismatch")).when(expenseRepository).delete(stored);

        assertThatThrownBy(() -> expenseService.delete("e1", ADMIN))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    // ---------- search ----------

    private static final Pageable SEARCH_PAGE = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "expenseDate"));
    private static final ExpenseFilter TRAVEL = new ExpenseFilter(null, ExpenseCategory.TRAVEL, null, null, null, null);

    @Test
    void search_employee_onlySearchesTheirOwnExpenses() {
        when(expenseRepository.search(TRAVEL, "ali-id", SEARCH_PAGE))
                .thenReturn(new PageImpl<>(List.of(expense("e1", "ali-id")), SEARCH_PAGE, 1));

        PageResponse<ExpenseResponse> page = expenseService.search(TRAVEL, ALI, SEARCH_PAGE);

        assertThat(page.content()).extracting(ExpenseResponse::id).containsExactly("e1");
        verify(expenseRepository).search(TRAVEL, "ali-id", SEARCH_PAGE); // the owner condition is always added
    }

    @Test
    void search_managerOrAdmin_searchesEveryonesExpenses() {
        when(expenseRepository.search(eq(TRAVEL), isNull(), eq(SEARCH_PAGE)))
                .thenReturn(new PageImpl<>(List.of(expense("e1", "ali-id"), expense("e2", "bob-id")), SEARCH_PAGE, 2));

        assertThat(expenseService.search(TRAVEL, SARA, SEARCH_PAGE).totalElements()).isEqualTo(2);
        assertThat(expenseService.search(TRAVEL, ADMIN, SEARCH_PAGE).totalElements()).isEqualTo(2);
    }

    @Test
    void search_fromAfterTo_throwsInvalidRangeAndSkipsTheQuery() {
        ExpenseFilter filter = new ExpenseFilter(null, null, Instant.parse("2026-12-31T00:00:00Z"),
                Instant.parse("2026-12-01T00:00:00Z"), null, null);

        assertThatThrownBy(() -> expenseService.search(filter, SARA, SEARCH_PAGE))
                .isInstanceOf(InvalidDateRangeException.class) // → 400
                .hasMessage("'from' must be before or equal to 'to'");
        verify(expenseRepository, never()).search(any(), any(), any());
    }

    @Test
    void search_minAmountAboveMaxAmount_throwsInvalidRangeAndSkipsTheQuery() {
        ExpenseFilter filter = new ExpenseFilter(null, null, null, null, new BigDecimal("5000"), new BigDecimal("1000"));

        assertThatThrownBy(() -> expenseService.search(filter, SARA, SEARCH_PAGE))
                .isInstanceOf(InvalidDateRangeException.class)
                .hasMessage("'minAmount' must be less than or equal to 'maxAmount'");
        verify(expenseRepository, never()).search(any(), any(), any());
    }

    @Test
    void search_equalEndsOrOnlyOneEnd_areAllowed() {
        when(expenseRepository.search(any(), isNull(), eq(SEARCH_PAGE)))
                .thenReturn(new PageImpl<>(List.of(), SEARCH_PAGE, 0));
        Instant moment = Instant.parse("2026-12-01T00:00:00Z");

        // from = to, minAmount = maxAmount (1000 and 1000.00 are the same amount)
        expenseService.search(new ExpenseFilter(null, null, moment, moment,
                new BigDecimal("1000"), new BigDecimal("1000.00")), SARA, SEARCH_PAGE);
        // only one end of each range
        expenseService.search(new ExpenseFilter(null, null, moment, null, null, new BigDecimal("1")), SARA, SEARCH_PAGE);
    }

    // ---------- helpers ----------

    private static CustomUserDetails user(String id, Role role) {
        return new CustomUserDetails(new User(id, "Test User", id + "@example.com", "$2a$10$hash", role, true,
                Instant.now()));
    }

    private static Expense expense(String id, String submittedBy) {
        return expense(id, submittedBy, ExpenseStatus.PENDING);
    }

    private static Expense expense(String id, String submittedBy, ExpenseStatus status) {
        Expense expense = new Expense();
        expense.setId(id);
        expense.setTitle("Team Lunch");
        expense.setAmount(new BigDecimal("1850.50"));
        expense.setCategory(ExpenseCategory.FOOD);
        expense.setExpenseDate(Instant.parse("2026-12-15T13:00:00Z"));
        expense.setStatus(status);
        expense.setSubmittedBy(submittedBy);
        expense.setCreatedAt(Instant.parse("2026-12-15T16:00:00Z"));
        return expense;
    }
}
