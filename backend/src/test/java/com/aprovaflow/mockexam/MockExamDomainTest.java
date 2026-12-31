package com.aprovaflow.mockexam;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.aprovaflow.common.exception.BusinessRuleException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class MockExamDomainTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID PLAN_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-12-30T15:00:00Z");

    @Test
    void calculatesDeterministicRawNetAndPercentageForCebraspeMultipleChoiceAndCustomModes() {
        MockExam cebraspe = MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "  Simulado PF #01 - Cebraspe  ",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.CEBRASPE,
                        null,
                        120,
                        80,
                        25,
                        15,
                        240,
                        "  Boa gestão de tempo  "),
                NOW);

        assertThat(cebraspe.getTitle()).isEqualTo("Simulado PF #01 - Cebraspe");
        assertThat(cebraspe.getNotes()).isEqualTo("Boa gestão de tempo");
        assertThat(cebraspe.getWrongPenalty()).isEqualByComparingTo("1.0000");
        assertThat(cebraspe.getRawScore()).isEqualByComparingTo("80.00");
        assertThat(cebraspe.getNetScore()).isEqualByComparingTo("55.00");
        assertThat(cebraspe.getNetPercentage()).isEqualByComparingTo("45.83");

        // Cebraspe permitindo nota líquida negativa quando erradas > certas
        MockExam cebraspeNegativo = MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Simulado Diagnóstico",
                        LocalDate.of(2026, 12, 10),
                        MockExamScoringMode.CEBRASPE,
                        null,
                        100,
                        20,
                        50,
                        30,
                        null,
                        null),
                NOW);

        assertThat(cebraspeNegativo.getRawScore()).isEqualByComparingTo("20.00");
        assertThat(cebraspeNegativo.getNetScore()).isEqualByComparingTo("-30.00");
        assertThat(cebraspeNegativo.getNetPercentage()).isEqualByComparingTo("-30.00");

        // Múltipla escolha: sem desconto por erro -> líquida == bruta
        MockExam multipleChoice = MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Simulado FGV",
                        LocalDate.of(2026, 12, 22),
                        MockExamScoringMode.MULTIPLE_CHOICE,
                        null,
                        80,
                        56,
                        20,
                        4,
                        210,
                        null),
                NOW);

        assertThat(multipleChoice.getWrongPenalty()).isEqualByComparingTo("0.0000");
        assertThat(multipleChoice.getRawScore()).isEqualByComparingTo("56.00");
        assertThat(multipleChoice.getNetScore()).isEqualByComparingTo("56.00");
        assertThat(multipleChoice.getNetPercentage()).isEqualByComparingTo("70.00");

        // Personalizado: fator 0.25 por questão errada e 4 casas decimais (0.3333)
        MockExam custom = MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Simulado Banca Própria",
                        LocalDate.of(2026, 12, 28),
                        MockExamScoringMode.CUSTOM,
                        new BigDecimal("0.25"),
                        100,
                        72,
                        20,
                        8,
                        180,
                        "   "),
                NOW);

        assertThat(custom.getNotes()).isNull();
        assertThat(custom.getWrongPenalty()).isEqualByComparingTo("0.2500");
        assertThat(custom.getRawScore()).isEqualByComparingTo("72.00");
        assertThat(custom.getNetScore()).isEqualByComparingTo("67.00");
        assertThat(custom.getNetPercentage()).isEqualByComparingTo("67.00");

        MockExam fourDecimals = MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Simulado 4 casas",
                        LocalDate.of(2026, 12, 29),
                        MockExamScoringMode.CUSTOM,
                        new BigDecimal("0.3333"),
                        100,
                        60,
                        30,
                        10,
                        null,
                        null),
                NOW);
        assertThat(fourDecimals.getWrongPenalty()).isEqualByComparingTo("0.3333");
        assertThat(fourDecimals.getNetScore()).isEqualByComparingTo("50.00");
    }

    @Test
    void rejectsInconsistentCountsInvalidCustomPenaltyDurationExceedingMaxAndLengths() {
        assertThatThrownBy(() -> MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Soma errada",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.CEBRASPE,
                        null,
                        120,
                        70,
                        30,
                        10,
                        null,
                        null),
                NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("soma");

        assertThatThrownBy(() -> MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Sem penalidade custom",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.CUSTOM,
                        null,
                        100,
                        50,
                        25,
                        25,
                        null,
                        null),
                NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("penalidade");

        assertThatThrownBy(() -> MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Penalidade negativa",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.CUSTOM,
                        new BigDecimal("-0.10"),
                        100,
                        50,
                        25,
                        25,
                        null,
                        null),
                NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("0 e 2");

        assertThatThrownBy(() -> MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Penalidade acima de 2",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.CUSTOM,
                        new BigDecimal("2.50"),
                        100,
                        50,
                        25,
                        25,
                        null,
                        null),
                NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("0 e 2");

        assertThatThrownBy(() -> MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Duração zero",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.MULTIPLE_CHOICE,
                        null,
                        50,
                        30,
                        20,
                        0,
                        0,
                        null),
                NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("duração");

        assertThatThrownBy(() -> MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Total acima do máximo",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.MULTIPLE_CHOICE,
                        null,
                        MockExam.MAX_TOTAL_QUESTIONS + 1,
                        MockExam.MAX_TOTAL_QUESTIONS + 1,
                        0,
                        0,
                        null,
                        null),
                NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("10000");

        assertThatThrownBy(() -> MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "a".repeat(MockExam.MAX_TITLE_LENGTH + 1),
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.MULTIPLE_CHOICE,
                        null,
                        50,
                        30,
                        20,
                        0,
                        null,
                        null),
                NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("150");

        assertThatThrownBy(() -> MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "Notas longas",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.MULTIPLE_CHOICE,
                        null,
                        50,
                        30,
                        20,
                        0,
                        null,
                        "b".repeat(MockExam.MAX_NOTES_LENGTH + 1)),
                NOW))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("500");

        assertThatThrownBy(() -> MockExam.record(
                USER_ID,
                new MockExam.Spec(
                        PLAN_ID,
                        "   ",
                        LocalDate.of(2026, 12, 20),
                        MockExamScoringMode.MULTIPLE_CHOICE,
                        null,
                        50,
                        30,
                        20,
                        0,
                        null,
                        null),
                NOW))
                .isInstanceOf(BusinessRuleException.class);
    }
}
