package com.salik.expensemanagement.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test for OpenApiConfig: no Spring, it just calls the @Bean method and checks what it builds.
 */
class OpenApiConfigTest {

    private final OpenAPI openApi = new OpenApiConfig().expenseManagementOpenApi();

    @Test
    void info_hasTheTitleAndVersion() {
        assertThat(openApi.getInfo().getTitle()).isEqualTo("Expense Management API");
        assertThat(openApi.getInfo().getVersion()).isEqualTo("1.0");
    }

    @Test
    void bearerScheme_givesSwaggerUiAnAuthorizeButtonForJwts() {
        SecurityScheme scheme = openApi.getComponents().getSecuritySchemes().get(OpenApiConfig.BEARER_AUTH);

        assertThat(scheme.getType()).isEqualTo(SecurityScheme.Type.HTTP);
        assertThat(scheme.getScheme()).isEqualTo("bearer"); // sent as "Authorization: Bearer <token>"
        assertThat(scheme.getBearerFormat()).isEqualTo("JWT");
    }

    @Test
    void everyEndpoint_usesTheBearerSchemeByDefault() {
        assertThat(openApi.getSecurity()).hasSize(1);
        assertThat(openApi.getSecurity().getFirst()).containsKey(OpenApiConfig.BEARER_AUTH);
    }
}
