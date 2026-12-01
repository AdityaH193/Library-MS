package com.library.dto;

import org.springframework.data.domain.Page;

import java.util.List;
import java.util.function.Function;

/**
 * Generic pagination envelope.
 *
 * <p>Exists so the API never serialises Spring Data's own {@code Page}
 * implementation. {@code PageImpl} has no stable JSON contract - Spring Boot
 * logs a warning about exactly this - and its shape has changed between
 * versions, which would silently break the Phase 4 client. Declaring the fields
 * here makes the contract ours.
 *
 * @param content       the rows for this page
 * @param page          zero-based page index
 * @param size          requested page size
 * @param totalElements matching rows across all pages
 * @param totalPages    total pages at this size
 * @param first         true when this is the first page
 * @param last          true when this is the final page
 */
public record PagedResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        boolean first,
        boolean last
) {

    /** Wraps a Spring Data page, mapping each entity through {@code mapper}. */
    public static <E, T> PagedResponse<T> from(Page<E> page, Function<E, T> mapper) {
        return new PagedResponse<>(
                page.getContent().stream().map(mapper).toList(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast()
        );
    }

    /** Wraps a page whose content is already mapped. */
    public static <T> PagedResponse<T> of(Page<?> page, List<T> content) {
        return new PagedResponse<>(
                content,
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages(),
                page.isFirst(),
                page.isLast()
        );
    }
}
