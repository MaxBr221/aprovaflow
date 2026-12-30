package com.aprovaflow.study;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class FatigueThermometerService {

    public static final int THRESHOLD_MINUTES = 60;
    private static final long THRESHOLD_SECONDS = THRESHOLD_MINUTES * 60L;
    private static final long MAX_BREAK_SECONDS = 15L * 60L;
    private static final long MIN_BASELINE_QUESTIONS = 5L;
    private static final long MIN_PROLONGED_QUESTIONS = 10L;
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100.00");
    private static final BigDecimal ATTENTION_DROP_POINTS = new BigDecimal("10.00");
    private static final BigDecimal HIGH_FATIGUE_DROP_POINTS = new BigDecimal("20.00");

    public FatigueThermometerResponse analyze(List<FatigueSessionSample> samples) {
        EvaluationSnapshot snapshot = evaluateSamples(samples);
        BigDecimal baselineAccuracy = computeAccuracy(snapshot.baselineAttempted, snapshot.baselineCorrect);
        BigDecimal prolongedAccuracy = computeAccuracy(snapshot.prolongedAttempted, snapshot.prolongedCorrect);
        BigDecimal dropPoints = computeDropPoints(baselineAccuracy, prolongedAccuracy);

        FatigueLevel level = classify(
                snapshot.baselineAttempted,
                snapshot.prolongedAttempted,
                dropPoints);
        boolean alertTriggered = level == FatigueLevel.ATTENTION || level == FatigueLevel.HIGH_FATIGUE;
        long maxContinuousMinutes = snapshot.maxContinuousSeconds / 60L;

        return new FatigueThermometerResponse(
                level,
                alertTriggered,
                THRESHOLD_MINUTES,
                maxContinuousMinutes,
                snapshot.baselineAttempted,
                baselineAccuracy,
                snapshot.prolongedAttempted,
                prolongedAccuracy,
                dropPoints,
                buildThermometerMessage(level, maxContinuousMinutes, dropPoints));
    }

    public FatigueAlertResponse evaluateLatestSession(List<FatigueSessionSample> samples) {
        EvaluationSnapshot snapshot = evaluateSamples(samples);
        if (snapshot.latestBlockDurationSeconds < THRESHOLD_SECONDS) {
            return null;
        }

        BigDecimal baselineAccuracy = computeAccuracy(snapshot.baselineAttempted, snapshot.baselineCorrect);
        BigDecimal currentAccuracy = computeAccuracy(
                snapshot.latestProlongedAttempted,
                snapshot.latestProlongedCorrect);
        BigDecimal dropPoints = computeDropPoints(baselineAccuracy, currentAccuracy);

        FatigueLevel level = classify(
                snapshot.baselineAttempted,
                snapshot.latestProlongedAttempted,
                dropPoints);
        if (level != FatigueLevel.ATTENTION && level != FatigueLevel.HIGH_FATIGUE) {
            return null;
        }

        long continuousMinutes = snapshot.latestBlockDurationSeconds / 60L;
        return new FatigueAlertResponse(
                level,
                continuousMinutes,
                baselineAccuracy,
                currentAccuracy,
                dropPoints,
                buildAlertMessage(level, continuousMinutes, baselineAccuracy, currentAccuracy, dropPoints));
    }

    private EvaluationSnapshot evaluateSamples(List<FatigueSessionSample> samples) {
        if (samples == null || samples.isEmpty()) {
            return EvaluationSnapshot.empty();
        }

        List<FatigueSessionSample> ordered = samples.stream()
                .sorted(Comparator.comparing(
                                FatigueSessionSample::finishedAt,
                                Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(
                                FatigueSessionSample::startedAt,
                                Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();

        long maxContinuousSeconds = 0L;
        long currentBlockDurationSeconds = 0L;
        long baselineAttempted = 0L;
        long baselineCorrect = 0L;
        long prolongedAttempted = 0L;
        long prolongedCorrect = 0L;
        long latestProlongedAttempted = 0L;
        long latestProlongedCorrect = 0L;
        Instant previousFinishedAt = null;

        for (FatigueSessionSample sample : ordered) {
            long duration = Math.max(0L, sample.durationSeconds());
            boolean continuesBlock = isWithinBreakThreshold(previousFinishedAt, sample.startedAt());

            if (continuesBlock) {
                currentBlockDurationSeconds += duration;
            } else {
                currentBlockDurationSeconds = duration;
                latestProlongedAttempted = 0L;
                latestProlongedCorrect = 0L;
            }

            if (currentBlockDurationSeconds > maxContinuousSeconds) {
                maxContinuousSeconds = currentBlockDurationSeconds;
            }

            long attempted = Math.max(0L, sample.questionsAttempted());
            long correct = Math.max(0L, Math.min(attempted, sample.questionsCorrect()));

            if (currentBlockDurationSeconds >= THRESHOLD_SECONDS) {
                prolongedAttempted += attempted;
                prolongedCorrect += correct;
                latestProlongedAttempted += attempted;
                latestProlongedCorrect += correct;
            } else {
                baselineAttempted += attempted;
                baselineCorrect += correct;
            }

            if (sample.finishedAt() != null) {
                previousFinishedAt = sample.finishedAt();
            }
        }

        return new EvaluationSnapshot(
                maxContinuousSeconds,
                currentBlockDurationSeconds,
                baselineAttempted,
                baselineCorrect,
                prolongedAttempted,
                prolongedCorrect,
                latestProlongedAttempted,
                latestProlongedCorrect);
    }

    private boolean isWithinBreakThreshold(Instant previousFinishedAt, Instant currentStartedAt) {
        if (previousFinishedAt == null || currentStartedAt == null) {
            return false;
        }
        long gapSeconds = Duration.between(previousFinishedAt, currentStartedAt).getSeconds();
        return gapSeconds >= 0L && gapSeconds <= MAX_BREAK_SECONDS;
    }

    private FatigueLevel classify(long baselineAttempted, long prolongedAttempted, BigDecimal dropPoints) {
        if (baselineAttempted < MIN_BASELINE_QUESTIONS
                || prolongedAttempted < MIN_PROLONGED_QUESTIONS
                || dropPoints == null) {
            return FatigueLevel.INSUFFICIENT_DATA;
        }
        if (dropPoints.compareTo(HIGH_FATIGUE_DROP_POINTS) >= 0) {
            return FatigueLevel.HIGH_FATIGUE;
        }
        if (dropPoints.compareTo(ATTENTION_DROP_POINTS) >= 0) {
            return FatigueLevel.ATTENTION;
        }
        return FatigueLevel.NORMAL;
    }

    private BigDecimal computeAccuracy(long attempted, long correct) {
        if (attempted <= 0L) {
            return null;
        }
        return BigDecimal.valueOf(correct)
                .multiply(ONE_HUNDRED)
                .divide(BigDecimal.valueOf(attempted), 2, RoundingMode.HALF_UP);
    }

    private BigDecimal computeDropPoints(BigDecimal baselineAccuracy, BigDecimal prolongedAccuracy) {
        if (baselineAccuracy == null || prolongedAccuracy == null) {
            return null;
        }
        return baselineAccuracy.subtract(prolongedAccuracy).setScale(2, RoundingMode.HALF_UP);
    }

    private String buildThermometerMessage(
            FatigueLevel level,
            long maxContinuousMinutes,
            BigDecimal dropPoints) {
        return switch (level) {
            case INSUFFICIENT_DATA ->
                "Registre sessões com questões antes e após 60 minutos contínuos para calibrar o termômetro de fadiga.";
            case NORMAL ->
                "Desempenho estável: sua taxa de acerto se manteve consistente mesmo após "
                        + maxContinuousMinutes
                        + " minutos de estudo contínuo.";
            case ATTENTION ->
                "Atenção: queda de "
                        + dropPoints.toPlainString()
                        + " p.p. no acerto após "
                        + THRESHOLD_MINUTES
                        + " minutos contínuos. Faça pausas de 15 minutos entre blocos.";
            case HIGH_FATIGUE ->
                "Fadiga alta detectada: queda de "
                        + dropPoints.toPlainString()
                        + " p.p. no acerto após "
                        + THRESHOLD_MINUTES
                        + " minutos contínuos. Interrompa o bloco ou descanse por 15 minutos.";
        };
    }

    private String buildAlertMessage(
            FatigueLevel level,
            long continuousMinutes,
            BigDecimal baselineAccuracy,
            BigDecimal currentAccuracy,
            BigDecimal dropPoints) {
        String severity = level == FatigueLevel.HIGH_FATIGUE ? "Fadiga alta" : "Sinal de fadiga";
        return severity
                + " após "
                + continuousMinutes
                + " min de estudo contínuo: acerto caiu de "
                + baselineAccuracy.toPlainString()
                + "% para "
                + currentAccuracy.toPlainString()
                + "% (-"
                + dropPoints.toPlainString()
                + " p.p.). Recomendamos uma pausa de 15 minutos.";
    }

    private record EvaluationSnapshot(
            long maxContinuousSeconds,
            long latestBlockDurationSeconds,
            long baselineAttempted,
            long baselineCorrect,
            long prolongedAttempted,
            long prolongedCorrect,
            long latestProlongedAttempted,
            long latestProlongedCorrect) {

        private static EvaluationSnapshot empty() {
            return new EvaluationSnapshot(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L);
        }
    }
}
