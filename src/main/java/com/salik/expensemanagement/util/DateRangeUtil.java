package com.salik.expensemanagement.util;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;

/**
 * Turns a year and month into the UTC Instant range used to query MongoDB.
 * The brief: "The database fields must remain Instant. Convert the requested year and month to an UTC
 * Instant range when querying MongoDB."
 *
 * Example: ofMonth(2026, 12)
 *   from = 2026-12-01T00:00:00Z   (included: the first moment of December)
 *   to   = 2027-01-01T00:00:00Z   (excluded: the first moment of January)
 *
 * Why "to" is the start of the NEXT month, and excluded:
 *   An end of 2026-12-31T23:59:59Z would miss anything in the last second of the month.
 *   The repository method matches this: findByExpenseDateGreaterThanEqualAndExpenseDateLessThan(from, to).
 *
 * The month is in UTC, like every date in this app: an expense at 2026-11-30T23:30:00Z belongs to
 * November, even though it is already 1 December in Pakistan (UTC+5).
 */
public final class DateRangeUtil {

    /** A range of moments: from is included, to is excluded. */
    public record DateRange(Instant from, Instant to) {
    }

    private DateRangeUtil() {
        // Only static methods: nobody needs an instance
    }

    /**
     * The whole of one calendar month in UTC. YearMonth knows how long each month is (28 to 31 days,
     * leap years included), so there are no month-length rules to get wrong.
     * A month outside 1–12 throws DateTimeException; the controller refuses it with 400 before it gets here.
     */
    public static DateRange ofMonth(int year, int month) {
        // Example values below are for year = 2026, month = 12.

        // A "month of a year" value → 2026-12. Month 13 would throw an error here.
        YearMonth yearMonth = YearMonth.of(year, month);

        // Read left to right:
        //   .atDay(1)                     → the 1st day of that month:     2026-12-01
        //   .atStartOfDay(ZoneOffset.UTC) → midnight on that day, in UTC:  2026-12-01T00:00Z
        //   .toInstant()                  → the Instant type we store in MongoDB: 2026-12-01T00:00:00Z
        Instant from = yearMonth.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        // The same, but .plusMonths(1) first moves to the NEXT month (2027-01) → 2027-01-01T00:00:00Z
        Instant to = yearMonth.plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        // Both in one object → DateRange[from=2026-12-01T00:00:00Z, to=2027-01-01T00:00:00Z]
        return new DateRange(from, to);
    }
}
