package com.aprovaflow.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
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
class UserSchemaAndRepositoryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-26T18:00:00Z");
    private static final String BCRYPT_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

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
    private UserRepository userRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void persistsLocalAndGoogleUsersAndFindsByEmailIgnoringCase() {
        User local = User.createLocal("Maria Silva", "maria@example.com", BCRYPT_HASH, NOW);
        User google = User.createGoogle("João Souza", "joao@example.com", NOW);

        userRepository.saveAndFlush(local);
        userRepository.saveAndFlush(google);

        User foundLocal = userRepository.findByEmailIgnoreCase("MARIA@EXAMPLE.COM").orElseThrow();
        User foundGoogle = userRepository.findByEmailIgnoreCase("Joao@Example.com").orElseThrow();

        assertThat(foundLocal.getId()).isEqualTo(local.getId());
        assertThat(foundLocal.getAuthProvider()).isEqualTo(AuthProvider.LOCAL);
        assertThat(foundLocal.getPasswordHash()).isEqualTo(BCRYPT_HASH);
        assertThat(foundLocal.getPlanType()).isEqualTo(PlanType.FREE);
        assertThat(foundLocal.getWeeklyGoalMinutes()).isEqualTo(600);
        assertThat(foundLocal.getCurrentStreakDays()).isZero();

        assertThat(foundGoogle.getId()).isEqualTo(google.getId());
        assertThat(foundGoogle.getAuthProvider()).isEqualTo(AuthProvider.GOOGLE);
        assertThat(foundGoogle.getPasswordHash()).isNull();
    }

    @Test
    void enforcesCaseInsensitiveUniqueEmailAndCheckConstraints() {
        String insertSql = """
                INSERT INTO users (id, name, email, password_hash, auth_provider, plan_type,
                                   weekly_goal_minutes, current_streak_days, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())
                """;

        jdbcTemplate.update(
                insertSql,
                UUID.randomUUID(),
                "Ana",
                "ana@example.com",
                BCRYPT_HASH,
                "LOCAL",
                "FREE",
                600,
                0);

        // Unicidade case-insensitive
        assertThatThrownBy(() -> jdbcTemplate.update(
                insertSql,
                UUID.randomUUID(),
                "Ana 2",
                "ANA@EXAMPLE.COM",
                BCRYPT_HASH,
                "LOCAL",
                "FREE",
                600,
                0))
                .isInstanceOf(DataIntegrityViolationException.class);

        // LOCAL sem password_hash
        assertThatThrownBy(() -> jdbcTemplate.update(
                insertSql,
                UUID.randomUUID(),
                "Sem Senha",
                "semsenha@example.com",
                null,
                "LOCAL",
                "FREE",
                600,
                0))
                .isInstanceOf(DataIntegrityViolationException.class);

        // auth_provider inválido
        assertThatThrownBy(() -> jdbcTemplate.update(
                insertSql,
                UUID.randomUUID(),
                "Invalido",
                "provider@example.com",
                BCRYPT_HASH,
                "FACEBOOK",
                "FREE",
                600,
                0))
                .isInstanceOf(DataIntegrityViolationException.class);

        // plan_type inválido
        assertThatThrownBy(() -> jdbcTemplate.update(
                insertSql,
                UUID.randomUUID(),
                "Plano",
                "plan@example.com",
                BCRYPT_HASH,
                "LOCAL",
                "ENTERPRISE",
                600,
                0))
                .isInstanceOf(DataIntegrityViolationException.class);

        // weekly_goal_minutes <= 0
        assertThatThrownBy(() -> jdbcTemplate.update(
                insertSql,
                UUID.randomUUID(),
                "Meta",
                "meta@example.com",
                BCRYPT_HASH,
                "LOCAL",
                "FREE",
                0,
                0))
                .isInstanceOf(DataIntegrityViolationException.class);

        // current_streak_days < 0
        assertThatThrownBy(() -> jdbcTemplate.update(
                insertSql,
                UUID.randomUUID(),
                "Streak",
                "streak@example.com",
                BCRYPT_HASH,
                "LOCAL",
                "FREE",
                600,
                -1))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
