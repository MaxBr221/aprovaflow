package com.aprovaflow.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BadRequestException;
import com.aprovaflow.study.FatigueLevel;
import com.aprovaflow.study.FatigueThermometerService;
import com.aprovaflow.study.SessionAnalyticsRow;
import com.aprovaflow.study.StudySessionRepository;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class AnalyticsServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T18:00:00Z");
    private static final LocalDate TODAY_UTC = LocalDate.of(2026, 12, 28);
    private static final UUID USER_ID = UUID.randomUUID();

    private final StudySessionRepository studySessionRepository = mock(StudySessionRepository.class);
    private final PlanLimitsPolicy planLimitsPolicy = mock(PlanLimitsPolicy.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final AnalyticsService service =
            new AnalyticsService(studySessionRepository, planLimitsPolicy, new FatigueThermometerService(), clock);

    @Test
    void computesContinuous7DayHoursRankedSubjectAccuracyAndQuestionsPerHourPace() {
        UUID penalId = UUID.randomUUID();
        UUID portId = UUID.randomUUID();
        UUID constId = UUID.randomUUID();
        UUID teoriaId = UUID.randomUUID();

        // Janela week = [2026-12-22 .. 2026-12-28] (7 dias)
        Instant expectedStart = LocalDate.of(2026, 12, 22).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant expectedEndExclusive = LocalDate.of(2026, 12, 29).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<SessionAnalyticsRow> rows = List.of(
                // 2026-12-22: 3600s em Penal (10 questões, 4 acertos -> 40.00%)
                new SessionAnalyticsRow(
                        penalId, "Direito Penal", "#DC2626", 3600, 10, 4,
                        Instant.parse("2026-12-22T14:00:00Z")),
                // 2026-12-22: mais 1800s em Penal (20 questões, 11 acertos) -> total Penal = 30q, 15c = 50.00%
                new SessionAnalyticsRow(
                        penalId, "Direito Penal", "#DC2626", 1800, 20, 11,
                        Instant.parse("2026-12-22T20:00:00Z")),
                // 2026-12-25: 1800s em Teoria pura (0 questões -> não deve aparecer no ranking de acerto)
                new SessionAnalyticsRow(
                        teoriaId, "Atualidades", "#F59E0B", 1800, 0, 0,
                        Instant.parse("2026-12-25T10:00:00Z")),
                // 2026-12-28: 3600s em Português (40 questões, 36 acertos -> 90.00%)
                new SessionAnalyticsRow(
                        portId, "Português", "#2563EB", 3600, 40, 36,
                        Instant.parse("2026-12-28T09:00:00Z")),
                // 2026-12-28: 1800s em Constitucional (20 questões, 14 acertos -> 70.00%)
                new SessionAnalyticsRow(
                        constId, "Constitucional", "#7C3AED", 1800, 20, 14,
                        Instant.parse("2026-12-28T15:00:00Z")));

        when(studySessionRepository.findAnalyticsRowsByUserIdAndFinishedAtBetween(
                USER_ID, expectedStart, expectedEndExclusive))
                .thenReturn(rows);

        AnalyticsResponse response = service.getAnalytics(USER_ID, null);

        assertThat(response.range()).isEqualTo(AnalyticsRange.WEEK);
        assertThat(response.startDate()).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(response.endDate()).isEqualTo(TODAY_UTC);

        // Total líquido: 3600 + 1800 + 1800 + 3600 + 1800 = 12600s = 3.50h; 90 questões / 3.5h = 25.71 q/h
        assertThat(response.totalDurationSeconds()).isEqualTo(12_600L);
        assertThat(response.totalHours()).isEqualByComparingTo("3.50");
        assertThat(response.totalQuestionsAttempted()).isEqualTo(90L);
        assertThat(response.totalQuestionsCorrect()).isEqualTo(65L);
        assertThat(response.averageQuestionsPerHour()).isEqualByComparingTo("25.71");

        // 7 dias contínuos com preenchimento 0.00h nos dias vazios
        assertThat(response.dailyHours()).hasSize(7);
        assertThat(response.dailyHours().get(0).date()).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(response.dailyHours().get(0).totalMinutes()).isEqualTo(90);
        assertThat(response.dailyHours().get(0).hours()).isEqualByComparingTo("1.50");
        assertThat(response.dailyHours().get(1).date()).isEqualTo(LocalDate.of(2026, 12, 23));
        assertThat(response.dailyHours().get(1).hours()).isEqualByComparingTo("0.00");
        assertThat(response.dailyHours().get(3).date()).isEqualTo(LocalDate.of(2026, 12, 25));
        assertThat(response.dailyHours().get(3).hours()).isEqualByComparingTo("0.50");
        assertThat(response.dailyHours().get(6).date()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(response.dailyHours().get(6).hours()).isEqualByComparingTo("1.50");

        // Ranking da matéria mais fraca para a mais forte (sem Atualidades de 0 questões)
        assertThat(response.subjectAccuracy()).hasSize(3);
        assertThat(response.subjectAccuracy())
                .extracting(SubjectAccuracyResponse::subjectName)
                .containsExactly("Direito Penal", "Constitucional", "Português");
        assertThat(response.subjectAccuracy().get(0).accuracyRate()).isEqualByComparingTo("50.00");
        assertThat(response.subjectAccuracy().get(1).accuracyRate()).isEqualByComparingTo("70.00");
        assertThat(response.subjectAccuracy().get(2).accuracyRate()).isEqualByComparingTo("90.00");
    }

    @Test
    void builds30DayBucketsForMonthHandlesZeroSessionsAndRejectsInvalidRange() {
        when(studySessionRepository.findAnalyticsRowsByUserIdAndFinishedAtBetween(
                eq(USER_ID), any(Instant.class), any(Instant.class)))
                .thenReturn(List.of());

        AnalyticsResponse monthEmpty = service.getAnalytics(USER_ID, "MONTH");

        assertThat(monthEmpty.range()).isEqualTo(AnalyticsRange.MONTH);
        assertThat(monthEmpty.startDate()).isEqualTo(TODAY_UTC.minusDays(29));
        assertThat(monthEmpty.endDate()).isEqualTo(TODAY_UTC);
        assertThat(monthEmpty.dailyHours()).hasSize(30);
        assertThat(monthEmpty.totalHours()).isEqualByComparingTo("0.00");
        assertThat(monthEmpty.averageQuestionsPerHour()).isEqualByComparingTo("0.00");
        assertThat(monthEmpty.subjectAccuracy()).isEmpty();

        assertThatThrownBy(() -> service.getAnalytics(USER_ID, "decade"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void evaluatesFatigueThermometerAcrossRangeSessions() {
        UUID topicId = UUID.randomUUID();
        Instant expectedStart = LocalDate.of(2026, 12, 22).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant expectedEndExclusive = LocalDate.of(2026, 12, 29).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<SessionAnalyticsRow> rows = List.of(
                new SessionAnalyticsRow(
                        topicId, "Direito Penal", "#DC2626", 2100, 20, 18,
                        Instant.parse("2026-12-28T13:00:00Z"),
                        Instant.parse("2026-12-28T13:35:00Z")),
                new SessionAnalyticsRow(
                        topicId, "Direito Penal", "#DC2626", 2100, 15, 9,
                        Instant.parse("2026-12-28T13:45:00Z"),
                        Instant.parse("2026-12-28T14:20:00Z")));

        when(studySessionRepository.findAnalyticsRowsByUserIdAndFinishedAtBetween(
                USER_ID, expectedStart, expectedEndExclusive))
                .thenReturn(rows);

        AnalyticsResponse response = service.getAnalytics(USER_ID, "week");

        assertThat(response.fatigueThermometer()).isNotNull();
        assertThat(response.fatigueThermometer().level()).isEqualTo(FatigueLevel.HIGH_FATIGUE);
        assertThat(response.fatigueThermometer().alertTriggered()).isTrue();
        assertThat(response.fatigueThermometer().maxContinuousMinutes()).isEqualTo(70L);
        assertThat(response.fatigueThermometer().baselineAccuracyRate()).isEqualByComparingTo("90.00");
        assertThat(response.fatigueThermometer().prolongedAccuracyRate()).isEqualByComparingTo("60.00");
        assertThat(response.fatigueThermometer().accuracyDropPoints()).isEqualByComparingTo("30.00");
    }

    @Test
    void computesDailyAccuracyAnd12Week12MonthEvolutionWithNullAccuracyForTheoryOnlyBuckets() {
        Instant rangeStart = LocalDate.of(2026, 12, 22).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant evolutionStart = LocalDate.of(2026, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant endExclusive = LocalDate.of(2026, 12, 29).atStartOfDay(ZoneOffset.UTC).toInstant();
        UUID subjectId = UUID.randomUUID();

        List<SessionAnalyticsRow> weekRows = List.of(
                new SessionAnalyticsRow(
                        subjectId, "Direito Penal", "#DC2626", 5400, 40, 36,
                        Instant.parse("2026-12-28T10:00:00Z")));

        List<SessionAnalyticsRow> evolutionRows = List.of(
                // 2026-03-15 -> mar/26: 1.00h, 50.00%
                new SessionAnalyticsRow(
                        subjectId, "Direito Penal", "#DC2626", 3600, 20, 10,
                        Instant.parse("2026-03-15T14:00:00Z")),
                // 2026-10-14 -> semana 2026-10-12 (idx 0) e out/26: 0.50h, 0 questões -> accuracy null
                new SessionAnalyticsRow(
                        subjectId, "Direito Penal", "#DC2626", 1800, 0, 0,
                        Instant.parse("2026-10-14T14:00:00Z")),
                // 2026-12-28 -> semana 2026-12-28 (idx 11) e dez/26: 1.50h, 90.00%
                new SessionAnalyticsRow(
                        subjectId, "Direito Penal", "#DC2626", 5400, 40, 36,
                        Instant.parse("2026-12-28T10:00:00Z")));

        when(studySessionRepository.findAnalyticsRowsByUserIdAndFinishedAtBetween(
                USER_ID, rangeStart, endExclusive))
                .thenReturn(weekRows);
        when(studySessionRepository.findAnalyticsRowsByUserIdAndFinishedAtBetween(
                USER_ID, evolutionStart, endExclusive))
                .thenReturn(evolutionRows);

        AnalyticsResponse response = service.getAnalytics(USER_ID, "week");

        // Dia 2026-12-28 tem acurácia 90.00%; dia vazio 2026-12-22 tem accuracyRate null
        assertThat(response.dailyHours().get(0).accuracyRate()).isNull();
        assertThat(response.dailyHours().get(6).questionsAttempted()).isEqualTo(40L);
        assertThat(response.dailyHours().get(6).accuracyRate()).isEqualByComparingTo("90.00");

        // 12 semanas contínuas (2026-10-12 .. 2026-12-28)
        assertThat(response.weeklyEvolution()).hasSize(12);
        EvolutionPointResponse week0 = response.weeklyEvolution().get(0);
        assertThat(week0.key()).isEqualTo("2026-10-12");
        assertThat(week0.hours()).isEqualByComparingTo("0.50");
        assertThat(week0.accuracyRate()).isNull();

        EvolutionPointResponse week11 = response.weeklyEvolution().get(11);
        assertThat(week11.key()).isEqualTo("2026-12-28");
        assertThat(week11.hours()).isEqualByComparingTo("1.50");
        assertThat(week11.accuracyRate()).isEqualByComparingTo("90.00");

        // 12 meses contínuos (2026-01 .. 2026-12)
        assertThat(response.monthlyEvolution()).hasSize(12);
        EvolutionPointResponse mar = response.monthlyEvolution().get(2);
        assertThat(mar.key()).isEqualTo("2026-03");
        assertThat(mar.label()).isEqualTo("mar/26");
        assertThat(mar.hours()).isEqualByComparingTo("1.00");
        assertThat(mar.accuracyRate()).isEqualByComparingTo("50.00");

        EvolutionPointResponse out = response.monthlyEvolution().get(9);
        assertThat(out.key()).isEqualTo("2026-10");
        assertThat(out.hours()).isEqualByComparingTo("0.50");
        assertThat(out.accuracyRate()).isNull();

        EvolutionPointResponse dez = response.monthlyEvolution().get(11);
        assertThat(dez.key()).isEqualTo("2026-12");
        assertThat(dez.label()).isEqualTo("dez/26");
        assertThat(dez.hours()).isEqualByComparingTo("1.50");
        assertThat(dez.accuracyRate()).isEqualByComparingTo("90.00");
    }
}
