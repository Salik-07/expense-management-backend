package com.salik.expensemanagement.repository;

import com.salik.expensemanagement.dto.request.ExpenseFilter;
import com.salik.expensemanagement.model.Expense;
import com.salik.expensemanagement.model.ExpenseCategory;
import com.salik.expensemanagement.model.ExpenseStatus;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the hand-written search query. MongoTemplate is a mock, so no database runs:
 * the tests capture the Query that would be sent to MongoDB and check what it contains.
 */
@ExtendWith(MockitoExtension.class)
class ExpenseRepositoryCustomImplTest {

    private static final ExpenseFilter NO_FILTERS = new ExpenseFilter(null, null, null, null, null, null);
    private static final Pageable FIRST_PAGE = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "expenseDate"));

    @Mock
    private MongoTemplate mongoTemplate;

    private ExpenseRepositoryCustomImpl repository;

    @BeforeEach
    void setUp() {
        repository = new ExpenseRepositoryCustomImpl(mongoTemplate);
    }

    @Test
    void search_noFiltersAndNoOwner_matchesEveryExpenseAndAppliesThePage() {
        when(mongoTemplate.find(any(Query.class), eq(Expense.class))).thenReturn(List.of());

        repository.search(NO_FILTERS, null, FIRST_PAGE);

        Query query = captureFindQuery();
        assertThat(query.getQueryObject()).isEmpty(); // {} matches everything
        assertThat(query.getLimit()).isEqualTo(20);
        assertThat(query.getSkip()).isZero();
        assertThat(query.getSortObject()).isEqualTo(new Document("expenseDate", -1));
    }

    @Test
    void search_everyFilterAndAnOwner_combinesThemAllWithAnd() {
        when(mongoTemplate.find(any(Query.class), eq(Expense.class))).thenReturn(List.of());
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        Instant to = Instant.parse("2026-12-31T23:59:59Z");
        ExpenseFilter filter = new ExpenseFilter(ExpenseStatus.APPROVED, ExpenseCategory.TRAVEL, from, to,
                new BigDecimal("1000"), new BigDecimal("10000"));

        repository.search(filter, "ali-id", FIRST_PAGE);

        assertThat(captureFindQuery().getQueryObject().getList("$and", Document.class)).containsExactly(
                new Document("submittedBy", "ali-id"),
                new Document("status", ExpenseStatus.APPROVED),
                new Document("category", ExpenseCategory.TRAVEL),
                new Document("expenseDate", new Document("$gte", from).append("$lte", to)),
                new Document("amount", new Document("$gte", new BigDecimal("1000"))
                        .append("$lte", new BigDecimal("10000"))));
    }

    @Test
    void search_onlyOneEndOfEachRange_addsOnlyThatEnd() {
        when(mongoTemplate.find(any(Query.class), eq(Expense.class))).thenReturn(List.of());
        Instant from = Instant.parse("2026-12-01T00:00:00Z");
        ExpenseFilter filter = new ExpenseFilter(null, null, from, null, null, new BigDecimal("500"));

        repository.search(filter, null, FIRST_PAGE);

        assertThat(captureFindQuery().getQueryObject().getList("$and", Document.class)).containsExactly(
                new Document("expenseDate", new Document("$gte", from)),
                new Document("amount", new Document("$lte", new BigDecimal("500"))));
    }

    @Test
    void search_fullPage_countsTheTotalWithTheSameFiltersButWithoutSkipAndLimit() {
        // The second page is full (20 of 20), so there may be more: the total must be counted
        Pageable secondPage = PageRequest.of(1, 20);
        when(mongoTemplate.find(any(Query.class), eq(Expense.class)))
                .thenReturn(Collections.nCopies(20, new Expense()));
        when(mongoTemplate.count(any(Query.class), eq(Expense.class))).thenReturn(57L);
        ExpenseFilter approved = new ExpenseFilter(ExpenseStatus.APPROVED, null, null, null, null, null);

        Page<Expense> page = repository.search(approved, null, secondPage);

        assertThat(page.getContent()).hasSize(20);
        assertThat(page.getTotalElements()).isEqualTo(57);
        assertThat(page.getTotalPages()).isEqualTo(3);

        ArgumentCaptor<Query> count = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).count(count.capture(), eq(Expense.class));
        assertThat(count.getValue().getQueryObject())
                .isEqualTo(new Document("$and", List.of(new Document("status", ExpenseStatus.APPROVED))));
        assertThat(count.getValue().isLimited()).isFalse(); // no "take only 20"
        assertThat(count.getValue().getSkip()).isLessThanOrEqualTo(0); // no "skip the first 20"
    }

    @Test
    void search_firstPageNotFull_skipsTheCountQuery() {
        // Page 0 returns only 4 of 20: the total is obviously 4
        when(mongoTemplate.find(any(Query.class), eq(Expense.class)))
                .thenReturn(Collections.nCopies(4, new Expense()));

        Page<Expense> page = repository.search(NO_FILTERS, null, FIRST_PAGE);

        assertThat(page.getTotalElements()).isEqualTo(4);
        verify(mongoTemplate, never()).count(any(Query.class), eq(Expense.class));
    }

    private Query captureFindQuery() {
        ArgumentCaptor<Query> query = ArgumentCaptor.forClass(Query.class);
        verify(mongoTemplate).find(query.capture(), eq(Expense.class));
        return query.getValue();
    }
}
