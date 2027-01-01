package com.apartmentledger.common.paging;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** One page of a long list. {@code page} starts at 0 and is the page returned, which may be earlier than the one asked for. */
public record PageResponse<T>(List<T> items, int page, int size, long total) {

    public static <E, T> PageResponse<T> of(Page<E> page, Function<List<E>, List<T>> toItems) {
        return new PageResponse<>(toItems.apply(page.getContent()), page.getNumber(), page.getSize(), page.getTotalElements());
    }

    public static <T> PageResponse<T> of(Page<T> page) {
        return of(page, Function.identity());
    }
}
