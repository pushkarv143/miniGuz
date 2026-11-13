package com.miniGaj.com.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    private static final String DESCRIPTION = """
            API Documentation for MiniGaj Platform - Land & Plot Management System.

            ## Authentication
            * **Customers**: `POST /api/v1/auth/customer/register`, verify the email, then `POST /api/v1/auth/login`
              (or Google: open `GET /api/v1/auth/google` in the browser).
            * **Employees**: invited by an admin, activate via the emailed link, then `POST /api/v1/auth/backoffice/login`.
            * Send the access token as `Authorization: Bearer <token>` (15 min). Renew with `POST /api/v1/auth/refresh`:
              refresh tokens rotate on every use, and re-using an old one revokes the session.
            * Browsers get the refresh token as an HttpOnly cookie; a cookie-based refresh must send `X-CSRF-Protection: 1`.

            ## Authorization
            * Permissions are resolved on the server for every request:
              **user DENY > user ALLOW > role permissions > default deny**.
            * Many permissions carry a scope: `OWN`, `TEAM`, `BRANCH` or `ALL`.
            * Each protected operation below states the permission it requires.

            ## Errors
            `{ "success": false, "error": { "code": "...", "message": "..." } }`.
            **401** means not authenticated (`UNAUTHENTICATED`, `TOKEN_EXPIRED`, `SESSION_REVOKED`, ...).
            **403** means authenticated but not allowed (`ACCESS_DENIED`, `ACCOUNT_INACTIVE`, ...).
            **429** `RATE_LIMITED` comes with a `Retry-After` header.
            """;

    @Bean
    public OpenAPI miniGajOpenAPI() {
        return new OpenAPI()
                .info(new Info().title("MiniGaj Enterprise Platform API")
                        .description(DESCRIPTION)
                        .version("v1.0.0")
                        .contact(new Contact()
                                .name("MiniGaj Dev Team")
                                .email("support@minigaj.com")))
                // Access token from /api/v1/auth/login; use "Authorize" in Swagger UI.
                .components(new Components().addSecuritySchemes("bearerAuth", new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")));
    }
}
