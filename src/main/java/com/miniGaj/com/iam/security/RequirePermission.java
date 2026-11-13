package com.miniGaj.com.iam.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.security.access.prepost.PreAuthorize;

/**
 * The caller must hold this permission (resolved server-side, never from the
 * token or the client). Works on controller and service methods, or a whole class.
 * <pre>
 *   &#64;RequirePermission(PermissionCodes.PROPERTY_UPDATE)
 *   &#64;PutMapping("/{id}")
 *   public ... update(...)
 * </pre>
 * For record-level scope (OWN/TEAM/BRANCH) also call
 * {@link AuthorizationService#requireAccess} once the record is loaded.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ ElementType.METHOD, ElementType.TYPE })
@PreAuthorize("@authz.has('{value}')")
public @interface RequirePermission {

	/** Permission code, use {@link PermissionCodes} constants. */
	String value();
}
