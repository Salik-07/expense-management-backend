package com.salik.expensemanagement.model;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * An expense an employee submits for review. Stored in the "expenses" collection.
 */
@Document(collection = "expenses")
/*
 * Indexes: like the index at the back of a book, they let MongoDB jump straight to
 * matching expenses instead of reading every one.
 *
 * How to read one:
 *   @CompoundIndex             An index on more than one field, sorted by the first field, then by the second
 *   name = "owner_created"     Its name in MongoDB, so you can recognise it later
 *   'submittedBy': 1           Sort first by who submitted it. 1 means ascending (A→Z, oldest→newest)
 *   'createdAt': -1            Then, within each person, by creation time. -1 means descending (newest first)
 *
 * Why these two: each index matches one list the app will show often.
 *
 * 1. owner_created, for "My expenses" (GET /api/expenses/my)
 *    - The question is: "Give me this employee's expenses, newest first."
 *    - The index already groups expenses by employee, with the newest at the top of each group.
 *    - MongoDB jumps to that employee's group and reads it in order. It doesn't scan everyone
 *      and doesn't sort anything.
 *
 * 2. status_created, for the pending queue (GET /api/expenses/pending)
 *    - The question is: "Give me all PENDING expenses, oldest first."
 *    - The index groups expenses by status, with the oldest at the top of each group.
 *    - Oldest first is fair, because whoever waited longest gets reviewed first.
 */
@CompoundIndex(name = "owner_created", def = "{'submittedBy': 1, 'createdAt': -1}")
@CompoundIndex(name = "status_created", def = "{'status': 1, 'createdAt': 1}")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Expense {

    @Id
    private String id;

    private String title;

    private String description;

    /** Stored as a real decimal number (Decimal128), so amount filters and sorting compare numbers, not text. */
    @Field(targetType = FieldType.DECIMAL128)
    private BigDecimal amount;

    @Indexed
    private ExpenseCategory category;

    /*
     * expenseDate: when the money was spent (UTC).
     *
     * expenseDate and createdAt are two different moments in time:
     *
     *                  expenseDate                          createdAt
     *   What it is     When the money was spent             When the expense was entered into the system
     *   Who sets it    The employee, in the request         The server, with Instant.now()
     *   Can it change? Yes. The employee can fix it         Never
     *                  while the expense is pending
     *   In the past?   Yes, and usually is.                 It's always "now" at creation
     *                  It can't be in the future
     *
     * Example: Ali takes a taxi on 28 November, but submits the expense on 3 December.
     *   - expenseDate = 28 November, when he spent the money
     *   - createdAt   = 3 December, when he submitted it
     *
     * Why we need expenseDate: company reports care about when money was spent.
     *   - Monthly report: "How much did we spend in November?" should include Ali's taxi,
     *     even though it was submitted in December. So the report groups by expenseDate.
     *   - Date filters: ?from=...&to=... searches by when the spending happened.
     *
     * createdAt is for ordering and history: "My expenses" shows the newest submissions first,
     * and the pending queue shows the oldest submissions first.
     *
     * @Indexed: the monthly report and the date filters both search by expenseDate, so an index
     * lets MongoDB jump straight to a date range, such as "everything in December", instead of
     * reading every expense.
     */
    @Indexed
    private Instant expenseDate;

    private ExpenseStatus status;

    /** users._id of the employee who submitted it. Always taken from the login token, never from the request. */
    private String submittedBy;

    /** users._id of the manager/admin who approved or rejected it; null until reviewed. */
    private String reviewedBy;

    private Instant reviewedAt;

    private Instant createdAt;

    /** Required when rejecting; null otherwise. */
    private String rejectionReason;

    /** Optimistic locking: if two reviewers save the same expense at once, the second save fails (409). */
    @Version
    private Long version;
}
