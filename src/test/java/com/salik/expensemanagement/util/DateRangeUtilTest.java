package com.salik.expensemanagement.util;

import com.salik.expensemanagement.util.DateRangeUtil.DateRange;
import org.junit.jupiter.api.Test;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for DateRangeUtil: year + month → [first instant of the month, first instant of the next month).
 */
class DateRangeUtilTest {

    @Test
    void ofMonth_december_endsAtTheStartOfJanuaryOfTheNextYear() {
        DateRange range = DateRangeUtil.ofMonth(2026, 12);

        assertThat(range.from()).isEqualTo(Instant.parse("2026-12-01T00:00:00Z"));
        assertThat(range.to()).isEqualTo(Instant.parse("2027-01-01T00:00:00Z"));
    }

    @Test
    void ofMonth_february_hasTheRightNumberOfDaysInLeapAndNormalYears() {
        DateRange leap = DateRangeUtil.ofMonth(2028, 2);
        DateRange normal = DateRangeUtil.ofMonth(2027, 2);

        assertThat(leap.to()).isEqualTo(Instant.parse("2028-03-01T00:00:00Z"));
        assertThat(Duration.between(leap.from(), leap.to())).isEqualTo(Duration.ofDays(29));
        assertThat(Duration.between(normal.from(), normal.to())).isEqualTo(Duration.ofDays(28));
    }

    @Test
    void ofMonth_monthOutside1To12_throws() {
        assertThatThrownBy(() -> DateRangeUtil.ofMonth(2026, 13)).isInstanceOf(DateTimeException.class);
        assertThatThrownBy(() -> DateRangeUtil.ofMonth(2026, 0)).isInstanceOf(DateTimeException.class);
    }
}
