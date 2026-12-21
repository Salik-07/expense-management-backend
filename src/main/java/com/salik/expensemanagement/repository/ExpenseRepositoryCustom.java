package com.salik.expensemanagement.repository;

import com.salik.expensemanagement.dto.request.ExpenseFilter;
import com.salik.expensemanagement.model.Expense;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/**
 * Repository methods we write by hand, because Spring Data can't generate them from a method name.
 *
 * Six optional filters give 2^6 = 64 combinations, far too many for methods like
 * findByStatusAndCategoryAndAmountBetween(...). So search builds one query from whichever filters are given.
 *
 * ExpenseRepository extends this interface, so services still call everything through ExpenseRepository.
 * Spring Data finds the code in ExpenseRepositoryCustomImpl (same name + "Impl") and plugs it in.
 */
public interface ExpenseRepositoryCustom {

    /**
     * One page of the expenses that match every filter that is set.
     *   - filter:      the optional filters; null fields are ignored
     *   - submittedBy: only this user's expenses, or null for everyone's
     *   - pageable:    page, size and sort order
     */
    Page<Expense> search(ExpenseFilter filter, String submittedBy, Pageable pageable);
}
