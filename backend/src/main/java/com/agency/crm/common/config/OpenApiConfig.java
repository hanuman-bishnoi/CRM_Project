package com.agency.crm.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/** API docs for dev and staging only; disabled in prod via springdoc.api-docs.enabled. */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI crmOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("CRM API")
                        .version("1.0.0")
                        .description("""
                                Sales + Telecaller + HR + Pharmacy operations CRM.

                                Multi-tenant: send `X-Tenant: <code>` on login. After login the tenant is
                                carried inside the access token, so the header is no longer required.

                                Auth: `Authorization: Bearer <access token>` (15 min). The refresh token is
                                set as an HttpOnly cookie and rotated on every `/auth/refresh` call.
                                """)
                        .contact(new Contact().name("Platform team"))
                        .license(new License().name("Proprietary")))
                .servers(List.of(
                        new Server().url("http://localhost:8080").description("Local"),
                        new Server().url("/").description("Current host")))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Access token from POST /api/v1/auth/login")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}
