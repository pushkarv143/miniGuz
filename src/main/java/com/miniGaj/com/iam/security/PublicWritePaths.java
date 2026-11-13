package com.miniGaj.com.iam.security;

import java.util.List;

/**
 * POST endpoints that authenticate callers themselves instead of with a user token
 * (e.g. payment-provider webhooks, verified by an HMAC signature). Modules contribute
 * beans of this type; {@link SecurityConfig} opens exactly these paths for POST.
 */
public interface PublicWritePaths {

	List<String> paths();
}
