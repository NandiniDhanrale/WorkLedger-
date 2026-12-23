package com.workledger.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI workLedgerOpenApi() {
        return new OpenAPI().info(new Info()
                .title("WorkLedger API")
                .version("1.0.0")
                .description("Workforce attendance, timesheet, and leave management REST API. "
                        + "Authentication is session-based (form login); mutating calls require a CSRF token."));
    }
}
