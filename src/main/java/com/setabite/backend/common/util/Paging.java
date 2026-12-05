package com.setabite.backend.common.util;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/** page < 0 ya size <= 0 par 500 ke bajaye safe values */
public final class Paging {

    private Paging() {}

    public static final int MAX_SIZE = 50;

    public static PageRequest of(int page, int size, Sort sort) {
        return PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_SIZE), sort);
    }
}
