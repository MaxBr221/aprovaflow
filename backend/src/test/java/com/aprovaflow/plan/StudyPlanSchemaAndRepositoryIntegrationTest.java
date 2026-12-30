package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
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
class StudyPlanSchemaAndRepositoryIntegrationTest {

    private static final Instant NOW = Instant.parse("2026-12-26T22:00:00Z");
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
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        userRepository.deleteAll();
    }

    @Test
    void persistsHierarchyEnforcesUserIsolationAndCascadesDeletes() {
        User studentA = userRepository.saveAndFlush(
                User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW));
        User studentB = userRepository.saveAndFlush(
                User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW));

        StudyPlan planA = studyPlanRepository.saveAndFlush(StudyPlan.create(
                studentA.getId(),
                "Receita Federal",
                "Auditor Fiscal",
                LocalDate.of(2027, 8, 20),
                true,
                NOW));

        Subject subject1 = subjectRepository.saveAndFlush(Subject.create(
                planA.getId(), studentA.getId(), "Direito Tributário", "#0EA5E9", 3, 1, NOW));
        Subject subject0 = subjectRepository.saveAndFlush(Subject.create(
                planA.getId(), studentA.getId(), "Contabilidade Geral", "#10B981", 2, 0, NOW));

        Topic topic1 = topicRepository.saveAndFlush(Topic.create(
                subject0.getId(),
                studentA.getId(),
                "Balanço Patrimonial",
                "https://www.qconcursos.com/questoes-de-concursos/cadernos/1",
                1,
                NOW));
        Topic topic0 = topicRepository.saveAndFlush(Topic.create(
                subject0.getId(),
                studentA.getId(),
                "Ativo e Passivo",
                null,
                0,
                NOW));

        // Isolamento por userId nos repositórios (ADR-0002)
        assertThat(studyPlanRepository.findByIdAndUserId(planA.getId(), studentB.getId())).isEmpty();
        assertThat(subjectRepository.findByIdAndUserId(subject0.getId(), studentB.getId())).isEmpty();
        assertThat(topicRepository.findByIdAndUserId(topic0.getId(), studentB.getId())).isEmpty();

        // Ordenação determinística do ciclo e dos tópicos
        List<Subject> orderedSubjects = subjectRepository
                .findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(planA.getId(), studentA.getId());
        assertThat(orderedSubjects).extracting(Subject::getName)
                .containsExactly("Contabilidade Geral", "Direito Tributário");

        List<Topic> orderedTopics = topicRepository
                .findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(subject0.getId(), studentA.getId());
        assertThat(orderedTopics).extracting(Topic::getName)
                .containsExactly("Ativo e Passivo", "Balanço Patrimonial");
        assertThat(topic1.getExternalQuestionsUrl())
                .isEqualTo("https://www.qconcursos.com/questoes-de-concursos/cadernos/1");

        // ON DELETE CASCADE: excluir usuário remove study_plans, subjects e topics em cascata
        userRepository.deleteById(studentA.getId());
        userRepository.flush();

        assertThat(studyPlanRepository.count()).isZero();
        assertThat(subjectRepository.count()).isZero();
        assertThat(topicRepository.count()).isZero();
    }

    @Test
    void enforcesSingleActivePlanPerUserCompositeForeignKeysAndCheckConstraints() {
        User studentA = userRepository.saveAndFlush(
                User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW));
        User studentB = userRepository.saveAndFlush(
                User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW));

        StudyPlan firstActive = studyPlanRepository.saveAndFlush(
                StudyPlan.create(studentA.getId(), "Edital 1", null, null, true, NOW));

        // Múltiplos editais inativos são permitidos, mas dois ativos para o mesmo user_id violam o índice parcial
        studyPlanRepository.saveAndFlush(
                StudyPlan.create(studentA.getId(), "Edital 2 Inativo", null, null, false, NOW));

        assertThatThrownBy(() -> studyPlanRepository.saveAndFlush(
                StudyPlan.create(studentA.getId(), "Edital 3 Ativo Duplicado", null, null, true, NOW)))
                .isInstanceOf(DataIntegrityViolationException.class);

        // Outro estudante pode ter seu próprio edital ativo normalmente
        studyPlanRepository.saveAndFlush(
                StudyPlan.create(studentB.getId(), "Edital Bruno Ativo", null, null, true, NOW));

        // FK composta bloqueia vincular matéria de Bruno ao edital de Ana
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO subjects (id, plan_id, user_id, name, color_hex, weight, cycle_order, created_at, updated_at)
                VALUES (?, ?, ?, 'Invasao', '#112233', 1, 0, NOW(), NOW())
                """, UUID.randomUUID(), firstActive.getId(), studentB.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);

        // CHECK de weight fora de 1..3
        assertThatThrownBy(() -> jdbcTemplate.update("""
                INSERT INTO subjects (id, plan_id, user_id, name, color_hex, weight, cycle_order, created_at, updated_at)
                VALUES (?, ?, ?, 'Peso Invalido', '#112233', 5, 0, NOW(), NOW())
                """, UUID.randomUUID(), firstActive.getId(), studentA.getId()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
