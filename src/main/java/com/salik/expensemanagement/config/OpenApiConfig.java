package com.salik.expensemanagement.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The header of the Swagger UI page (http://localhost:8080/swagger-ui.html) and its "Authorize" button.
 *
 * springdoc finds the endpoints by itself by reading the controllers. This class only adds what it can't
 * guess: the title, and how a caller logs in. Without the bearer scheme below, Swagger UI has no
 * "Authorize" button, so every protected endpoint would answer 401 when tried from the page.
 *
 * How it is used on the page:
 *   1. POST /api/auth/login → copy the "token" from the answer
 *   2. click "Authorize", paste the token (without "Bearer "), click Authorize
 *   3. every request from the page now carries the header Authorization: Bearer <token>
 */
@Configuration
public class OpenApiConfig {

    /** The scheme's name: links the security requirement below to the scheme in components. */
    public static final String BEARER_AUTH = "bearerAuth";

    @Bean
    public OpenAPI expenseManagementOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("Expense Management API")
                        .version("1.0")
                        .description("Employees submit expenses; managers approve or reject them. "
                                + "To try a protected endpoint: log in with POST /api/auth/login, copy the token, "
                                + "click Authorize and paste it."))
                // The "Authorize" button: an HTTP bearer token, in the JWT format
                .components(new Components().addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                        .type(SecurityScheme.Type.HTTP)
                        .scheme("bearer")
                        .bearerFormat("JWT")))
                // Send that token with every request from the page (a lock icon on each endpoint)
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }
}
