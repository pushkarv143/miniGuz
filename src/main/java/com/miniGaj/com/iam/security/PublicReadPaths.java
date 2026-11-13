package com.miniGaj.com.iam.security;

import java.util.List;

/**
 * GET endpoints a module serves to anonymous visitors (e.g. listing search).
 * Modules contribute beans of this type; {@link SecurityConfig} opens exactly these
 * paths for GET, so IAM never has to know the business modules. Each endpoint still
 * declares {@code @PreAuthorize("permitAll()")} for the startup verifier.
 */
public interface PublicReadPaths {

	List<String> paths();
}
