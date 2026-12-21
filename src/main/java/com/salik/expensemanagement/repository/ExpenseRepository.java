package com.salik.expensemanagement.repository;

import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;

import java.time.Instant;
import java.util.List;

/**
 * Reads and writes expenses in MongoDB.
 * Like UserRepository, Spring Data generates every method from its name.
 * Only services use this; controllers never touch repositories.
 *
 * It also extends ExpenseRepositoryCustom, which adds the hand-written search (see ExpenseRepositoryCustomImpl).
 */
public interface ExpenseRepository extends MongoRepository<Expense, String>, ExpenseRepositoryCustom {

    // --- Required by the brief ---

    /** All expenses submitted by one user (users._id). */
    List<Expense> findBySubmittedBy(String submittedBy);

    /** All expenses with one status, e.g. PENDING. */
    List<Expense> findByStatus(ExpenseStatus status);

    /** All expenses in one category, e.g. TRAVEL. */
    List<Expense> findByCategory(ExpenseCategory category);

    // --- Added for the app's lists and reports ---

    /** "My expenses", newest first. Uses the owner_created index. */
    List<Expense> findBySubmittedByOrderByCreatedAtDesc(String submittedBy);

    /**
     * "My expenses", one page at a time. The Pageable says which page, how many per page, and the
     * sort order (newest first by default, set in ExpenseController); Spring Data adds skip/limit/sort
     * to the query and also counts the total. Uses the owner_created index.
     */
    Page<Expense> findBySubmittedBy(String submittedBy, Pageable pageable);

    /** Pending queue, oldest first, so whoever waited longest is reviewed first. Uses the status_created index. */
    List<Expense> findByStatusOrderByCreatedAtAsc(ExpenseStatus status);

    /**
     * Pending queue, one page at a time. The Pageable carries the sort order (oldest first by default,
     * set in ExpenseController). Uses the status_created index.
     */
    Page<Expense> findByStatus(ExpenseStatus status, Pageable pageable);

    /**
     * Monthly report: expenses spent in [from, to), i.e. from is included and to is excluded.
     * Example for December 2026: from = 2026-12-01T00:00:00Z, to = 2027-01-01T00:00:00Z.
     * Not "Between": an end of 23:59:59 would miss anything in the last second of the month.
     * Uses the expenseDate index.
     */
    List<Expense> findByExpenseDateGreaterThanEqualAndExpenseDateLessThan(Instant from, Instant to);
}
