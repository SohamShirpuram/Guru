package com.janaseva.common;

import java.util.List;
import java.util.Set;

/**
 * Bounded pagination, sorting, and filtering helper.
 */
public record PageQuery(int page, int size, String sortBy, String direction) {
    public static final int MAX_SIZE = 100;

    public PageQuery {
        if (page < 0) throw new IllegalArgumentException("page must be >= 0");
        if (size < 1 || size > MAX_SIZE) throw new IllegalArgumentException("size must be between 1 and " + MAX_SIZE);
        sortBy = (sortBy == null || sortBy.isBlank()) ? "created_at" : sortBy.strip();
        direction = "ASC".equalsIgnoreCase(direction) ? "ASC" : "DESC";
    }

    public int offset() {
        return page * size;
    }

    public String validatedOrderBy(Set<String> allowedColumns, String defaultColumn) {
        String col = allowedColumns.contains(sortBy) ? sortBy : defaultColumn;
        return col + " " + direction;
    }

    public record PagedResult<T>(List<T> items, int page, int size, long totalElements, int totalPages) {
        public static <T> PagedResult<T> of(List<T> items, PageQuery query, long total) {
            int pages = (int) Math.ceil((double) total / query.size());
            return new PagedResult<>(List.copyOf(items), query.page(), query.size(), total, pages);
        }
    }
}
