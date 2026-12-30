package com.aprovaflow.plan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class StudyPlanDomainTest {

    private static final Instant NOW = Instant.parse("2026-12-26T22:00:00Z");
    private static final UUID USER_ID = UUID.randomUUID();

    @Test
    void createsUpdatesAndActivatesStudyPlanWithNormalizedText() {
        StudyPlan plan = StudyPlan.create(
                USER_ID,
                "  Polícia Federal - Agente  ",
                "  Foco em Contabilidade e TI  ",
                LocalDate.of(2027, 5, 16),
                false,
                NOW);

        assertThat(plan.getId()).isNotNull();
        assertThat(plan.getUserId()).isEqualTo(USER_ID);
        assertThat(plan.getName()).isEqualTo("Polícia Federal - Agente");
        assertThat(plan.getDescription()).isEqualTo("Foco em Contabilidade e TI");
        assertThat(plan.getExamDate()).isEqualTo(LocalDate.of(2027, 5, 16));
        assertThat(plan.isActive()).isFalse();

        Instant later = NOW.plusSeconds(60);
        plan.activate(later);
        assertThat(plan.isActive()).isTrue();
        assertThat(plan.getUpdatedAt()).isEqualTo(later);

        plan.updateDetails("PF Administrativo", "   ", null, later.plusSeconds(60));
        assertThat(plan.getName()).isEqualTo("PF Administrativo");
        assertThat(plan.getDescription()).isNull();
        assertThat(plan.getExamDate()).isNull();

        assertThatThrownBy(() -> StudyPlan.create(USER_ID, "   ", null, null, false, NOW))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void validatesSubjectHexColorWeightAndCycleOrder() {
        UUID planId = UUID.randomUUID();
        Subject subject = Subject.create(
                planId,
                USER_ID,
                "  Direito Constitucional  ",
                " #2563eb ",
                3,
                0,
                NOW);

        assertThat(subject.getName()).isEqualTo("Direito Constitucional");
        assertThat(subject.getColorHex()).isEqualTo("#2563EB");
        assertThat(subject.getWeight()).isEqualTo(3);
        assertThat(subject.getCycleOrder()).isZero();

        subject.updateCycleOrder(4, NOW.plusSeconds(30));
        assertThat(subject.getCycleOrder()).isEqualTo(4);

        assertThatThrownBy(() -> Subject.create(planId, USER_ID, "TI", "azul", 2, 0, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> Subject.create(planId, USER_ID, "TI", "#FFF", 2, 0, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> Subject.create(planId, USER_ID, "TI", "#2563EB", 0, 0, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> Subject.create(planId, USER_ID, "TI", "#2563EB", 4, 0, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> Subject.create(planId, USER_ID, "TI", "#2563EB", 2, -1, NOW))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void validatesTopicExternalQuestionsUrlAndCompletionToggle() {
        UUID subjectId = UUID.randomUUID();
        Topic topic = Topic.create(
                subjectId,
                USER_ID,
                "  Controle de Constitucionalidade  ",
                "  https://www.tecconcursos.com.br/s/Q12345  ",
                0,
                NOW);

        assertThat(topic.getName()).isEqualTo("Controle de Constitucionalidade");
        assertThat(topic.getExternalQuestionsUrl()).isEqualTo("https://www.tecconcursos.com.br/s/Q12345");
        assertThat(topic.isCompleted()).isFalse();

        topic.toggleCompleted(NOW.plusSeconds(10));
        assertThat(topic.isCompleted()).isTrue();

        topic.toggleCompleted(NOW.plusSeconds(20));
        assertThat(topic.isCompleted()).isFalse();

        Topic withoutUrl = Topic.create(subjectId, USER_ID, "Direitos Fundamentais", "   ", 1, NOW);
        assertThat(withoutUrl.getExternalQuestionsUrl()).isNull();

        assertThatThrownBy(() -> Topic.create(
                subjectId, USER_ID, "XSS", "javascript:alert(1)", 0, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> Topic.create(
                subjectId, USER_ID, "FTP", "ftp://files.example.com/q", 0, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> Topic.create(
                subjectId, USER_ID, "Invalida", "nao-e-url", 0, NOW))
                .isInstanceOf(BusinessRuleException.class);
        assertThatThrownBy(() -> Topic.create(
                subjectId, USER_ID, "Ordem negativa", null, -1, NOW))
                .isInstanceOf(BusinessRuleException.class);
    }
}
