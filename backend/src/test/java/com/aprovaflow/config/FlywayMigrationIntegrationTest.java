package com.aprovaflow.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Clock;
import java.time.ZoneOffset;
import java.util.UUID;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@Tag("integration")
@Testcontainers
@SpringBootTest(properties = {
    "APROVAFLOW_DOTENV_IMPORT=optional:classpath:non-existent.properties",
    "JWT_SECRET=test-jwt-secret-with-at-least-32-bytes-length!"
})
class FlywayMigrationIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine")
            .withDatabaseName("aprovaflow_test")
            .withUsername("aprovaflow")
            .withPassword("aprovaflow");

    @DynamicPropertySource
    static void configureDatasource(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", POSTGRES::getJdbcUrl);
        registry.add("DB_USERNAME", POSTGRES::getUsername);
        registry.add("DB_PASSWORD", POSTGRES::getPassword);
    }

    @Autowired
    private DataSource dataSource;

    @Autowired
    private Flyway flyway;

    @Autowired
    private Environment environment;

    @Autowired
    private Clock clock;

    @Test
    void flywayAppliesBaselineMigrationWithPgcryptoAndSafeSettings() throws Exception {
        assertThat(environment.getProperty("spring.flyway.validate-on-migrate", Boolean.class))
                .isTrue();
        assertThat(environment.getProperty("spring.flyway.baseline-on-migrate", Boolean.class))
                .isFalse();
        assertThat(environment.getProperty("spring.jpa.properties.hibernate.jdbc.time_zone"))
                .isEqualTo("UTC");
        assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);

        flyway.validate();

        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement()) {
            try (ResultSet history = statement.executeQuery(
                    "SELECT version, success FROM flyway_schema_history WHERE version = '1'")) {
                assertThat(history.next()).isTrue();
                assertThat(history.getString("version")).isEqualTo("1");
                assertThat(history.getBoolean("success")).isTrue();
            }

            try (ResultSet ext = statement.executeQuery(
                    "SELECT extname FROM pg_extension WHERE extname = 'pgcrypto'")) {
                assertThat(ext.next()).isTrue();
                assertThat(ext.getString("extname")).isEqualTo("pgcrypto");
            }

            try (ResultSet uuid = statement.executeQuery("SELECT gen_random_uuid()::text")) {
                assertThat(uuid.next()).isTrue();
                assertThat(UUID.fromString(uuid.getString(1))).isNotNull();
            }

            try (ResultSet tz = statement.executeQuery("SHOW TimeZone")) {
                assertThat(tz.next()).isTrue();
                assertThat(tz.getString(1)).isEqualToIgnoringCase("UTC");
            }
        }
    }
}
