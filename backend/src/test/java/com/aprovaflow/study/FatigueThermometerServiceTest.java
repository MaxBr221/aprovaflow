package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class FatigueThermometerServiceTest {

    private final FatigueThermometerService service = new FatigueThermometerService();

    @Test
    void detectsHighFatigueWhenAccuracyDropsAfter60ContinuousMinutesWithShortBreaks() {
        // Sessão 1 (bloco 1): 30 min, 20q, 17c (85.00%)
        Instant s1Start = Instant.parse("2026-12-28T10:00:00Z");
        Instant s1End = Instant.parse("2026-12-28T10:30:00Z");

        // Bloco 2 (2h depois): 35 min (10q, 8c = 80%) + pausa de 10 min (<= 15m) + 35 min (15q, 9c = 60%)
        // Total contínuo no bloco 2 = 70 min >= 60 min; faixa < 60m = 30q/25c = 83.33%; >= 60m = 15q/9c = 60.00%
        Instant s2Start = Instant.parse("2026-12-28T12:30:00Z");
        Instant s2End = Instant.parse("2026-12-28T13:05:00Z");
        Instant s3Start = Instant.parse("2026-12-28T13:15:00Z");
        Instant s3End = Instant.parse("2026-12-28T13:50:00Z");

        List<FatigueSessionSample> samples = List.of(
                new FatigueSessionSample(1800, 20, 17, s1Start, s1End),
                new FatigueSessionSample(2100, 10, 8, s2Start, s2End),
                new FatigueSessionSample(2100, 15, 9, s3Start, s3End));

        FatigueThermometerResponse analysis = service.analyze(samples);

        assertThat(analysis.level()).isEqualTo(FatigueLevel.HIGH_FATIGUE);
        assertThat(analysis.alertTriggered()).isTrue();
        assertThat(analysis.thresholdMinutes()).isEqualTo(60);
        assertThat(analysis.maxContinuousMinutes()).isEqualTo(70L);
        assertThat(analysis.baselineQuestionsAttempted()).isEqualTo(30L);
        assertThat(analysis.baselineAccuracyRate()).isEqualByComparingTo("83.33");
        assertThat(analysis.prolongedQuestionsAttempted()).isEqualTo(15L);
        assertThat(analysis.prolongedAccuracyRate()).isEqualByComparingTo("60.00");
        assertThat(analysis.accuracyDropPoints()).isEqualByComparingTo("23.33");

        FatigueAlertResponse immediateAlert = service.evaluateLatestSession(samples);
        assertThat(immediateAlert).isNotNull();
        assertThat(immediateAlert.level()).isEqualTo(FatigueLevel.HIGH_FATIGUE);
        assertThat(immediateAlert.continuousMinutes()).isEqualTo(70L);
        assertThat(immediateAlert.accuracyDropPoints()).isEqualByComparingTo("23.33");

        // Sessão curta posterior após pausa longa (> 15 min) não dispara alerta imediato
        Instant s4Start = Instant.parse("2026-12-28T16:00:00Z");
        Instant s4End = Instant.parse("2026-12-28T16:20:00Z");
        List<FatigueSessionSample> withFreshSession = List.of(
                samples.get(0), samples.get(1), samples.get(2),
                new FatigueSessionSample(1200, 10, 5, s4Start, s4End));
        assertThat(service.evaluateLatestSession(withFreshSession)).isNull();
    }

    @Test
    void distinguishesAttentionNormalAndInsufficientDataBoundaries() {
        // Queda exata de 12 pp -> ATTENTION
        List<FatigueSessionSample> attentionSamples = List.of(
                new FatigueSessionSample(
                        1800, 20, 16,
                        Instant.parse("2026-12-28T09:00:00Z"),
                        Instant.parse("2026-12-28T09:30:00Z")),
                new FatigueSessionSample(
                        4200, 25, 17,
                        Instant.parse("2026-12-28T10:00:00Z"),
                        Instant.parse("2026-12-28T11:10:00Z")));
        FatigueThermometerResponse attention = service.analyze(attentionSamples);
        assertThat(attention.level()).isEqualTo(FatigueLevel.ATTENTION);
        assertThat(attention.alertTriggered()).isTrue();
        assertThat(attention.accuracyDropPoints()).isEqualByComparingTo("12.00");

        // Queda pequena de 4 pp (< 10 pp) -> NORMAL sem alerta
        List<FatigueSessionSample> normalSamples = List.of(
                new FatigueSessionSample(
                        1800, 20, 16,
                        Instant.parse("2026-12-28T09:00:00Z"),
                        Instant.parse("2026-12-28T09:30:00Z")),
                new FatigueSessionSample(
                        4200, 25, 19,
                        Instant.parse("2026-12-28T10:00:00Z"),
                        Instant.parse("2026-12-28T11:10:00Z")));
        FatigueThermometerResponse normal = service.analyze(normalSamples);
        assertThat(normal.level()).isEqualTo(FatigueLevel.NORMAL);
        assertThat(normal.alertTriggered()).isFalse();
        assertThat(service.evaluateLatestSession(normalSamples)).isNull();

        // Poucas questões após 60 min (< 10) -> INSUFFICIENT_DATA sem alerta
        List<FatigueSessionSample> insufficientSamples = List.of(
                new FatigueSessionSample(
                        1800, 20, 18,
                        Instant.parse("2026-12-28T09:00:00Z"),
                        Instant.parse("2026-12-28T09:30:00Z")),
                new FatigueSessionSample(
                        4200, 5, 1,
                        Instant.parse("2026-12-28T10:00:00Z"),
                        Instant.parse("2026-12-28T11:10:00Z")));
        FatigueThermometerResponse insufficient = service.analyze(insufficientSamples);
        assertThat(insufficient.level()).isEqualTo(FatigueLevel.INSUFFICIENT_DATA);
        assertThat(insufficient.alertTriggered()).isFalse();
        assertThat(service.evaluateLatestSession(insufficientSamples)).isNull();
    }
}
