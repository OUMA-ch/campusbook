package com.campusbook.page;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;

/** Our own JSON format for every paginated list, so it does not depend on a Spring class. */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <E, T> PageResponse<T> from(Page<E> page, Function<E, T> toResponse) {
        return new PageResponse<>(page.getContent().stream().map(toResponse).toList(),
                page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }
}
