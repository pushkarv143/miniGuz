package com.miniGaj.com.iam.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.security.access.prepost.PreAuthorize;

/**
 * Explicitly marks an endpoint as "any signed-in user, no specific permission"
 * (e.g. their own profile). Exists so that forgetting an authorization rule is
 * a startup error rather than a silent default - see {@link EndpointAuthorizationVerifier}.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.METHOD, ElementType.TYPE })
@PreAuthorize("isAuthenticated()")
public @interface AuthenticatedOnly {
}
