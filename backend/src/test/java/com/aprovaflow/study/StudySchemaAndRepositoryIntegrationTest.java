package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.plan.StudyPlan;
import com.aprovaflow.plan.StudyPlanRepository;
import com.aprovaflow.plan.Subject;
import com.aprovaflow.plan.SubjectRepository;
import com.aprovaflow.plan.Topic;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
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
class StudySchemaAndRepositoryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-28T16:30:00Z");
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
    private StudyPlanRepository studyPlanRepository;

    @Autowired
    private SubjectRepository subjectRepository;

    @Autowired
    private TopicRepository topicRepository;

    @Autowired
    private StudySessionRepository studySessionRepository;

    @Autowired
    private ReviewScheduleRepository reviewScheduleRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void persistsSessionsAndReviewsEnforcesUserIsolationIndexesAndCascades() {
        User studentA = userRepository.saveAndFlush(
                User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW));
        User studentB = userRepository.saveAndFlush(
                User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW));

        StudyPlan planA = studyPlanRepository.saveAndFlush(
                StudyPlan.create(studentA.getId(), "Polícia Federal", null, null, true, NOW));
        Subject subjectA = subjectRepository.saveAndFlush(
                Subject.create(planA.getId(), studentA.getId(), "Direito Penal", "#DC2626", 3, 0, NOW));
        Topic topicA1 = topicRepository.saveAndFlush(
                Topic.create(subjectA.getId(), studentA.getId(), "Teoria do Crime", null, 0, NOW));
        Topic topicA2 = topicRepository.saveAndFlush(
                Topic.create(subjectA.getId(), studentA.getId(), "Inquérito Policial", null, 1, NOW));

        StudySession earlierSession = studySessionRepository.saveAndFlush(StudySession.record(
                topicA1.getId(),
                studentA.getId(),
                StudyType.THEORY,
                1800,
                0,
                0,
                NOW.minusSeconds(7200),
                NOW.minusSeconds(5400),
                NOW.minusSeconds(5400)));
        StudySession latestSession = studySessionRepository.saveAndFlush(StudySession.record(
                topicA1.getId(),
                studentA.getId(),
                StudyType.QUESTIONS,
                2400,
                20,
                17,
                NOW.minusSeconds(2400),
                NOW,
                NOW));

        ReviewSchedule masteredReview = reviewScheduleRepository.saveAndFlush(ReviewSchedule.create(
                topicA1.getId(),
                studentA.getId(),
                new BigDecimal("85.00"),
                ReviewStatus.MASTERED,
                NOW,
                LocalDate.of(2027, 1, 27),
                NOW));
        ReviewSchedule criticalReview = reviewScheduleRepository.saveAndFlush(ReviewSchedule.create(
                topicA2.getId(),
                studentA.getId(),
                new BigDecimal("45.00"),
                ReviewStatus.CRITICAL,
                NOW,
                LocalDate.of(2026, 12, 30),
                NOW));

        // Isolamento por userId e ordenação determinística nos repositórios
        assertThat(studySessionRepository.findByIdAndUserId(latestSession.getId(), studentB.getId())).isEmpty();
        assertThat(reviewScheduleRepository.findByTopicIdAndUserId(topicA1.getId(), studentB.getId())).isEmpty();

        List<StudySession> sessions = studySessionRepository
                .findAllByUserIdOrderByFinishedAtDescIdDesc(studentA.getId());
        assertThat(sessions).extracting(StudySession::getId)
                .containsExactly(latestSession.getId(), earlierSession.getId());

        List<ReviewSchedule> reviews = reviewScheduleRepository
                .findAllByUserIdOrderByNextReviewDateAscIdAsc(studentA.getId());
        assertThat(reviews).extracting(ReviewSchedule::getId)
                .containsExactly(criticalReview.getId(), masteredReview.getId());

        // Índices esperados na migration V4 existem no PostgreSQL
        Integer sessionIndexCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM pg_indexes
                WHERE tablename = 'study_sessions' AND indexname = 'idx_sessions_user_date'
                """, Integer.class);
        Integer reviewIndexCount = jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM pg_indexes
                WHERE tablename = 'review_schedules' AND indexname = 'idx_reviews_user_next_date'
                """, Integer.class);
        assertThat(sessionIndexCount).isEqualTo(1);
        assertThat(reviewIndexCount).isEqualTo(1);

        // ON DELETE CASCADE a partir do tópico remove sessões e revisão associadas
        topicRepository.deleteById(topicA1.getId());
        topicRepository.flush();

        assertThat(studySessionRepository.count()).isZero();
        assertThat(reviewScheduleRepository.count()).isEqualTo(1);

        // ON DELETE CASCADE a partir do usuário remove o restante
        userRepository.deleteById(studentA.getId());
        userRepository.flush();
        assertThat(reviewScheduleRepository.count()).isZero();
    }

    @Test
    void enforcesUniqueReviewPerTopicCompositeForeignKeysAndCheckConstraints() {
        User studentA = userRepository.saveAndFlush(
                User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW));
        User studentB = userRepository.saveAndFlush(
                User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW));

        StudyPlan planA = studyPlanRepository.saveAndFlush(
                StudyPlan.create(studentA.getId(), "Tribunais", null, null, true, NOW));
        Subject subjectA = subjectRepository.saveAndFlush(
                Subject.create(planA.getId(), studentA.getId(), "Constitucional", "#7C3AED", 3, 0, NOW));
        Topic topicA = topicRepository.saveAndFlush(
                Topic.create(subjectA.getId(), studentA.getId(), "Controle Concentrado", null, 0, NOW));

        reviewScheduleRepository.saveAndFlush(ReviewSchedule.create(
                topicA.getId(),
                studentA.getId(),
                null,
                ReviewStatus.ATTENTION,
                NOW,
                LocalDate.of(2027, 1, 4),
                NOW));

        // UNIQUE(topic_id) impede duas agendas de revisão para o mesmo tópico
        assertThatThrownBy(() -> reviewScheduleRepository.saveAndFlush(ReviewSchedule.create(
                topicA.getId(),
                studentA.getId(),
                new BigDecimal("90.00"),
                ReviewStatus.MASTERED,
                NOW,
                LocalDate.of(2027, 1, 27),
                NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);

        // FK composta bloqueia registrar sessão de Bruno no tópico de Ana
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO study_sessions (
                    id, topic_id, user_id, study_type, duration_seconds,
                    questions_attempted, questions_correct, started_at, finished_at, created_at
                ) VALUES (?, ?, ?, 'QUESTIONS', 1200, 10, 8, NOW() - INTERVAL '20 minutes', NOW(), NOW())
                """, UUID.randomUUID(), topicA.getId(), studentB.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // CHECK questions_correct <= questions_attempted no banco
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO study_sessions (
                    id, topic_id, user_id, study_type, duration_seconds,
                    questions_attempted, questions_correct, started_at, finished_at, created_at
                ) VALUES (?, ?, ?, 'QUESTIONS', 1200, 10, 12, NOW() - INTERVAL '20 minutes', NOW(), NOW())
                """, UUID.randomUUID(), topicA.getId(), studentA.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // CHECK duration_seconds > 0 no banco
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO study_sessions (
                    id, topic_id, user_id, study_type, duration_seconds,
                    questions_attempted, questions_correct, started_at, finished_at, created_at
                ) VALUES (?, ?, ?, 'THEORY', 0, 0, 0, NOW(), NOW(), NOW())
                """, UUID.randomUUID(), topicA.getId(), studentA.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
