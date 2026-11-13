package com.miniGaj.com.iam.config;

import java.util.Map;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

import com.miniGaj.com.iam.security.AuthenticatedOnly;
import com.miniGaj.com.iam.security.RequirePermission;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.BooleanSchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

/**
 * Generates the authorization part of the API docs from the code itself, so it
 * cannot drift: every IAM operation shows the permission it requires (also as the
 * {@code x-required-permission} extension) and the standard error responses.
 */
@Configuration
public class IamOpenApiConfig {

	private static final String ERROR_SCHEMA = "ErrorResponse";
	private static final String IAM_PACKAGE = "com.miniGaj.com.iam";

	@Bean
	public OpenApiCustomizer iamErrorSchema() {
		return openApi -> {
			if (openApi.getComponents() == null) {
				openApi.setComponents(new Components());
			}
			Schema<?> error = new ObjectSchema()
					.addProperty("code", new StringSchema().example("ACCESS_DENIED"))
					.addProperty("message", new StringSchema().example("You do not have permission to perform this operation"))
					.addProperty("details", new ObjectSchema().description("Optional, e.g. field violations"));
			openApi.getComponents().addSchemas(ERROR_SCHEMA, new ObjectSchema()
					.addProperty("success", new BooleanSchema().example(false))
					.addProperty("error", error));
		};
	}

	@Bean
	public OperationCustomizer iamAuthorizationDocs() {
		return (Operation operation, HandlerMethod handler) -> {
			if (!handler.getBeanType().getPackageName().startsWith(IAM_PACKAGE)) {
				return operation;
			}
			RequirePermission permission = findAnnotation(handler, RequirePermission.class);
			if (permission != null) {
				append(operation, "**Requires permission:** `" + permission.value() + "`"
						+ " (scope-checked against the target where applicable).");
				operation.addExtension("x-required-permission", permission.value());
				addErrors(operation, Map.of("401", "Not authenticated", "403", "Missing permission or scope (ACCESS_DENIED)"));
			} else if (findAnnotation(handler, AuthenticatedOnly.class) != null) {
				append(operation, "**Requires:** any signed-in user.");
				addErrors(operation, Map.of("401", "Not authenticated"));
			}
			addErrors(operation, Map.of("400", "Validation failed (VALIDATION_FAILED / MALFORMED_REQUEST)",
					"429", "Too many requests (RATE_LIMITED); see Retry-After"));
			return operation;
		};
	}

	private static <A extends java.lang.annotation.Annotation> A findAnnotation(HandlerMethod handler, Class<A> type) {
		A onMethod = AnnotatedElementUtils.findMergedAnnotation(handler.getMethod(), type);
		return onMethod != null ? onMethod : AnnotatedElementUtils.findMergedAnnotation(handler.getBeanType(), type);
	}

	private static void append(Operation operation, String text) {
		String current = operation.getDescription();
		operation.setDescription(current == null || current.isBlank() ? text : current + "\n\n" + text);
	}

	private static void addErrors(Operation operation, Map<String, String> errors) {
		ApiResponses responses = operation.getResponses() == null ? new ApiResponses() : operation.getResponses();
		errors.forEach((status, description) -> {
			if (!responses.containsKey(status)) {
				responses.addApiResponse(status, new ApiResponse().description(description).content(new Content()
						.addMediaType("application/json", new MediaType()
								.schema(new Schema<>().$ref("#/components/schemas/" + ERROR_SCHEMA)))));
			}
		});
		operation.setResponses(responses);
	}
}
