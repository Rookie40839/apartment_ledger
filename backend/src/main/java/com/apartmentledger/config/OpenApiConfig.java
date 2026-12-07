package com.apartmentledger.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration
@Profile("dev")
public class OpenApiConfig {

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("ApartmentLedger API")
                        .version("1.0.0"))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth",
                                new SecurityScheme()
                                        .name("bearerAuth")
                                        .type(SecurityScheme.Type.HTTP)
                                        .scheme("bearer")
                                        .bearerFormat("JWT")));
    }

    @Bean
    public OpenApiCustomizer securityAndMediaTypeCustomizer() {
        return openApi -> {
            if (openApi.getPaths() == null) return;
            openApi.getPaths().forEach((path, pathItem) -> {
                boolean isPublic = path.contains("/auth/")
                        || path.contains("/invite/")
                        || path.contains("/register")
                        || path.contains("/app/version-check")
                        || path.contains("webhooks");

                pathItem.readOperations().forEach(operation -> {
                    if (!isPublic) {
                        operation.addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
                    }
                    if (operation.getResponses() != null) {
                        operation.getResponses().forEach((code, response) -> {
                            Content content = response.getContent();
                            if (content != null && content.containsKey("*/*")) {
                                MediaType mediaType = content.remove("*/*");
                                content.put(org.springframework.http.MediaType.APPLICATION_JSON_VALUE, mediaType);
                            }
                        });
                    }
                });
            });
        };
    }
}
