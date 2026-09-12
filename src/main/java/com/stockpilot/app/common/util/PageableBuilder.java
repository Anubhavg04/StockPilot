package com.stockpilot.app.common.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * Builds a {@link Pageable} from the explicit {@code page/size/sort/direction}
 * query parameters used across the API, clamping the page size to a safe upper
 * bound to protect the database from oversized requests.
 */
public final class PageableBuilder {

    private static final int MAX_SIZE = 100;

    private PageableBuilder() {
    }

    public static Pageable of(int page, int size, String sort, String direction) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_SIZE);
        Sort.Direction dir = "asc".equalsIgnoreCase(direction) ? Sort.Direction.ASC : Sort.Direction.DESC;
        String sortField = (sort == null || sort.isBlank()) ? "createdAt" : sort;
        return PageRequest.of(safePage, safeSize, Sort.by(dir, sortField));
    }
}
