package com.campusbook.config;

import java.time.LocalDateTime;

import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

/**
 * The Swagger page (/swagger-ui.html). It needs a login like any other page, but its calls to /api use
 * the email and the password given with the "Authorize" button, because the API ignores the session.
 */
@Configuration
public class OpenApiConfig {

    private static final String BASIC = "basic";

    static {
        // The default example ends with "Z", and the API refuses a time zone.
        SpringDocUtils.getConfig().replaceWithSchema(LocalDateTime.class, new StringSchema()
                .description("Heure locale du campus, sans fuseau horaire.")
                .example("2030-03-05T10:00"));
    }

    @Bean
    OpenAPI openApi() {
        return new OpenAPI()
                .info(new Info().title("API CampusBook").version("1.0")
                        .description("Réservation de salles. Cliquez sur « Authorize », puis entrez votre email "
                                + "et votre mot de passe : la connexion aux pages ne suffit pas pour l'API."))
                .components(new Components().addSecuritySchemes(BASIC,
                        new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("basic")))
                .addSecurityItem(new SecurityRequirement().addList(BASIC));
    }
}
