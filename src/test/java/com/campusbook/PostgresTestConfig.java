package com.campusbook;

import java.util.Map;

import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * One container for all the tests: started once, on a free port, then removed by Testcontainers when
 * the tests end. Flyway applies the real migrations in it.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfig {

    /** Same image as compose.yaml. The data stays in memory: it starts faster, and it is temporary anyway. */
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17-alpine")
            .withTmpFs(Map.of("/var/lib/postgresql/data", "rw"));

    static {
        POSTGRES.start();
    }

    /** Spring Boot uses it instead of spring.datasource.url. The container is not a bean: no context may stop it. */
    @Bean
    JdbcConnectionDetails testDatabase() {
        return new JdbcConnectionDetails() {

            @Override
            public String getJdbcUrl() {
                return POSTGRES.getJdbcUrl();
            }

            @Override
            public String getUsername() {
                return POSTGRES.getUsername();
            }

            @Override
            public String getPassword() {
                return POSTGRES.getPassword();
            }
        };
    }
}
