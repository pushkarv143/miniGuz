package com.miniGaj.com.iam.google;

/** Google sign-in failed on the Google side (bad code, invalid ID token, unverified email...). */
public class GoogleLoginException extends RuntimeException {

	private static final long serialVersionUID = 1L;

	public GoogleLoginException(String message) {
		super(message);
	}

	public GoogleLoginException(String message, Throwable cause) {
		super(message, cause);
	}
}
