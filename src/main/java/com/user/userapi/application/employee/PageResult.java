package com.user.userapi.application.employee;

import java.util.List;
import java.util.Objects;

/**
 * One page of results plus the total number of elements matching the filters.
 */
public record PageResult<T>(List<T> items, long totalElements, int page, int size) {

    public PageResult {
        items = List.copyOf(Objects.requireNonNull(items, "items"));
    }

    public int totalPages() {
        if (size <= 0) {
            return 0;
        }
        return (int) ((totalElements + size - 1) / size);
    }
}
