package com.miniGaj.com.iam.api;

import java.util.List;
import java.util.function.Function;

import org.springframework.data.domain.Page;

/** Stable page shape for list endpoints (independent of Spring's Page JSON). */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

	public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
		return of(page, page.getContent().stream().map(mapper).toList());
	}

	public static <E, T> PageResponse<T> of(Page<E> page, List<T> content) {
		return new PageResponse<>(content, page.getNumber(), page.getSize(), page.getTotalElements(),
				page.getTotalPages());
	}
}
