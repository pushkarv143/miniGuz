package com.miniGaj.com.iam.exception;

import lombok.Getter;

/** Business/security failure that maps directly to an {@link ErrorCode} response. */
@Getter
public class ApiException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	private final ErrorCode errorCode;
	private final transient Object details;

	public ApiException(ErrorCode errorCode) {
		this(errorCode, errorCode.getDefaultMessage(), null);
	}

	public ApiException(ErrorCode errorCode, String message) {
		this(errorCode, message, null);
	}

	public ApiException(ErrorCode errorCode, String message, Object details) {
		super(message);
		this.errorCode = errorCode;
		this.details = details;
	}
}
