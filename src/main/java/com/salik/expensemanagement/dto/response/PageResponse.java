package com.salik.expensemanagement.dto.response;

import org.springframework.data.domain.Page;

import java.util.List;

/**
 * Example: "my expenses", page 0 of 2, with 20 per page and 23 expenses in total:
 * {
 *   "content": [ ...the 20 expenses on this page... ],
 *   "page": 0,
 *   "size": 20,
 *   "totalElements": 23,
 *   "totalPages": 2
 * }
 *
 * Why our own record instead of returning Spring's Page directly? Page's JSON has many extra
 * internal fields, and Spring itself warns that its shape may change. This record keeps the
 * response small and stable.
 *
 * @param content       the items on this page
 * @param page          this page's number, starting at 0
 * @param size          the most items one page can hold
 * @param totalElements how many items there are on all pages together
 * @param totalPages    how many pages there are
 * @param <T>           the item type, e.g. ExpenseResponse
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    /** Copies the numbers out of Spring Data's Page. Convert the items first, e.g. page.map(mapper::toResponse). */
    public static <T> PageResponse<T> from(Page<T> page) {
        return new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages());
    }
}
