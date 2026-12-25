package com.salik.expensemanagement.repository;

import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import java.time.Instant;
import java.util.List;

/**
 * Reads and writes expenses in MongoDB.
 * Like UserRepository, Spring Data generates the methods from their names (one has a written @Query, see below).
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
     *
     * Why a written @Query and not a name like findByExpenseDateGreaterThanEqualAndExpenseDateLessThan:
     * Spring Data builds that name into two separate "expenseDate" conditions, and one MongoDB query
     * document cannot hold the same field twice, so it fails at runtime. Here both conditions sit
     * inside one "expenseDate" entry: { expenseDate: { $gte: from, $lt: to } }.
     * ?0 and ?1 are replaced by the first and second parameter.
     */
    @Query("{ 'expenseDate': { '$gte': ?0, '$lt': ?1 } }")
    List<Expense> findByExpenseDateRange(Instant from, Instant to);

    /**
     * Deleting a user: did they submit or review any expense? Pass the same user id twice:
     * existsBySubmittedByOrReviewedBy(id, id). true → the user has history and can't be deleted.
     */
    boolean existsBySubmittedByOrReviewedBy(String submittedBy, String reviewedBy);
}
