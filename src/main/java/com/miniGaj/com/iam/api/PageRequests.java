package com.miniGaj.com.iam.api;

import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import com.miniGaj.com.iam.exception.ApiException;
import com.miniGaj.com.iam.exception.ErrorCode;

/**
 * Builds a Pageable from request params. Sort fields are whitelisted (API name ->
 * entity property) so clients cannot sort by arbitrary or sensitive columns.
 */
public final class PageRequests {

	public static final int MAX_SIZE = 100;

	private PageRequests() {
	}

	/**
	 * @param sort "field" or "field,asc|desc"; null uses {@code defaultSort}
	 */
	public static Pageable of(int page, int size, String sort, Map<String, String> sortable, Sort defaultSort) {
		if (page < 0 || size < 1 || size > MAX_SIZE) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED,
					"page must be >= 0 and size between 1 and " + MAX_SIZE);
		}
		if (sort == null || sort.isBlank()) {
			return PageRequest.of(page, size, defaultSort);
		}
		String[] parts = sort.split(",", 2);
		String property = sortable.get(parts[0].trim());
		if (property == null) {
			throw new ApiException(ErrorCode.VALIDATION_FAILED,
					"Unsupported sort field '" + parts[0].trim() + "'. Allowed: " + sortable.keySet());
		}
		Sort.Direction direction = parts.length > 1 && parts[1].trim().equalsIgnoreCase("asc")
				? Sort.Direction.ASC : Sort.Direction.DESC;
		return PageRequest.of(page, size, Sort.by(direction, property));
	}
}
