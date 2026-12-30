package com.aprovaflow.dashboard;

import com.aprovaflow.study.FatigueSessionSample;
import com.aprovaflow.study.FatigueThermometerResponse;
import com.aprovaflow.study.FatigueThermometerService;
import com.aprovaflow.study.SessionAnalyticsRow;
import com.aprovaflow.study.StudySessionRepository;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AnalyticsService {

    private static final BigDecimal ZERO_TWO_DECIMALS =
            BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
    private static final BigDecimal ONE_HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal SECONDS_PER_HOUR = BigDecimal.valueOf(3600);
    private static final int EVOLUTION_WEEKS = 12;
    private static final int EVOLUTION_MONTHS = 12;
    private static final String[] PT_BR_MONTHS = {
        "jan", "fev", "mar", "abr", "mai", "jun",
        "jul", "ago", "set", "out", "nov", "dez"
    };

    private final StudySessionRepository studySessionRepository;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final FatigueThermometerService fatigueThermometerService;
    private final Clock clock;

    public AnalyticsService(
            StudySessionRepository studySessionRepository,
            PlanLimitsPolicy planLimitsPolicy,
            FatigueThermometerService fatigueThermometerService,
            Clock clock) {
        this.studySessionRepository = studySessionRepository;
        this.planLimitsPolicy = planLimitsPolicy;
        this.fatigueThermometerService = fatigueThermometerService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public AnalyticsResponse getAnalytics(UUID currentUserId, String rawRange) {
        AnalyticsRange range = AnalyticsRange.fromQueryParam(rawRange);
        planLimitsPolicy.requireAnalyticsRangeAllowed(
                currentUserId,
                range.getDays(),
                range.name().toLowerCase(Locale.ROOT));
        LocalDate endDate = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        LocalDate startDate = endDate.minusDays(range.getDays() - 1L);

        Instant rangeStart = startDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant rangeEndExclusive = endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<SessionAnalyticsRow> rows = studySessionRepository
                .findAnalyticsRowsByUserIdAndFinishedAtBetween(
                        currentUserId, rangeStart, rangeEndExclusive);

        Map<LocalDate, BucketAccumulator> dailyBuckets = new LinkedHashMap<>();
        for (int i = 0; i < range.getDays(); i++) {
            dailyBuckets.put(startDate.plusDays(i), new BucketAccumulator());
        }

        Map<UUID, SubjectAccumulator> subjects = new LinkedHashMap<>();
        long totalDurationSeconds = 0L;
        long totalQuestionsAttempted = 0L;
        long totalQuestionsCorrect = 0L;

        for (SessionAnalyticsRow row : rows) {
            totalDurationSeconds += row.durationSeconds();
            totalQuestionsAttempted += row.questionsAttempted();
            totalQuestionsCorrect += row.questionsCorrect();

            LocalDate studyDateUtc = LocalDate.ofInstant(row.finishedAt(), ZoneOffset.UTC);
            BucketAccumulator dayBucket = dailyBuckets.get(studyDateUtc);
            if (dayBucket != null) {
                dayBucket.add(row.durationSeconds(), row.questionsAttempted(), row.questionsCorrect());
            }

            subjects.computeIfAbsent(
                    row.subjectId(),
                    ignored -> new SubjectAccumulator(
                            row.subjectId(),
                            row.subjectName(),
                            row.subjectColorHex()))
                    .addQuestions(row.questionsAttempted(), row.questionsCorrect());
        }

        List<DailyStudyHoursResponse> dailyHours = new ArrayList<>(range.getDays());
        for (Map.Entry<LocalDate, BucketAccumulator> entry : dailyBuckets.entrySet()) {
            BucketAccumulator acc = entry.getValue();
            dailyHours.add(new DailyStudyHoursResponse(
                    entry.getKey(),
                    Math.toIntExact(acc.durationSeconds / 60L),
                    toHours(acc.durationSeconds),
                    acc.questionsAttempted,
                    acc.questionsCorrect,
                    computeAccuracyOrNull(acc.questionsAttempted, acc.questionsCorrect)));
        }

        List<SessionAnalyticsRow> evolutionRows =
                fetchEvolutionRows(currentUserId, endDate, rangeEndExclusive);
        List<EvolutionPointResponse> weeklyEvolution = buildWeeklyEvolution(evolutionRows, endDate);
        List<EvolutionPointResponse> monthlyEvolution = buildMonthlyEvolution(evolutionRows, endDate);

        List<SubjectAccuracyResponse> subjectAccuracy = subjects.values().stream()
                .filter(acc -> acc.questionsAttempted > 0)
                .map(SubjectAccumulator::toResponse)
                .sorted(Comparator.comparing(SubjectAccuracyResponse::accuracyRate)
                        .thenComparing(
                                Comparator.comparingLong(SubjectAccuracyResponse::questionsAttempted)
                                        .reversed())
                        .thenComparing(SubjectAccuracyResponse::subjectName))
                .toList();

        List<FatigueSessionSample> fatigueSamples = rows.stream()
                .map(row -> new FatigueSessionSample(
                        row.durationSeconds(),
                        row.questionsAttempted(),
                        row.questionsCorrect(),
                        row.startedAt(),
                        row.finishedAt()))
                .toList();
        FatigueThermometerResponse fatigueThermometer = fatigueThermometerService.analyze(fatigueSamples);

        return new AnalyticsResponse(
                range,
                startDate,
                endDate,
                totalDurationSeconds,
                toHours(totalDurationSeconds),
                totalQuestionsAttempted,
                totalQuestionsCorrect,
                computePacePerHour(totalQuestionsAttempted, totalDurationSeconds),
                dailyHours,
                weeklyEvolution,
                monthlyEvolution,
                subjectAccuracy,
                fatigueThermometer);
    }

    private List<EvolutionPointResponse> buildWeeklyEvolution(
            List<SessionAnalyticsRow> evolutionRows, LocalDate endDate) {
        LocalDate currentWeekStart = endDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate firstWeekStart = currentWeekStart.minusWeeks(EVOLUTION_WEEKS - 1L);

        Map<LocalDate, BucketAccumulator> buckets = new LinkedHashMap<>();
        for (int i = 0; i < EVOLUTION_WEEKS; i++) {
            buckets.put(firstWeekStart.plusWeeks(i), new BucketAccumulator());
        }

        for (SessionAnalyticsRow row : evolutionRows) {
            LocalDate weekStart = LocalDate.ofInstant(row.finishedAt(), ZoneOffset.UTC)
                    .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            BucketAccumulator acc = buckets.get(weekStart);
            if (acc != null) {
                acc.add(row.durationSeconds(), row.questionsAttempted(), row.questionsCorrect());
            }
        }

        List<EvolutionPointResponse> points = new ArrayList<>(EVOLUTION_WEEKS);
        for (Map.Entry<LocalDate, BucketAccumulator> entry : buckets.entrySet()) {
            LocalDate weekStart = entry.getKey();
            BucketAccumulator acc = entry.getValue();
            String label = String.format("%02d/%02d", weekStart.getDayOfMonth(), weekStart.getMonthValue());
            points.add(new EvolutionPointResponse(
                    weekStart.toString(),
                    label,
                    weekStart,
                    weekStart.plusDays(6),
                    Math.toIntExact(acc.durationSeconds / 60L),
                    toHours(acc.durationSeconds),
                    acc.questionsAttempted,
                    acc.questionsCorrect,
                    computeAccuracyOrNull(acc.questionsAttempted, acc.questionsCorrect)));
        }
        return points;
    }

    private List<EvolutionPointResponse> buildMonthlyEvolution(
            List<SessionAnalyticsRow> evolutionRows, LocalDate endDate) {
        YearMonth currentMonth = YearMonth.from(endDate);
        YearMonth firstMonth = currentMonth.minusMonths(EVOLUTION_MONTHS - 1L);

        Map<YearMonth, BucketAccumulator> buckets = new LinkedHashMap<>();
        for (int i = 0; i < EVOLUTION_MONTHS; i++) {
            buckets.put(firstMonth.plusMonths(i), new BucketAccumulator());
        }

        for (SessionAnalyticsRow row : evolutionRows) {
            YearMonth ym = YearMonth.from(LocalDate.ofInstant(row.finishedAt(), ZoneOffset.UTC));
            BucketAccumulator acc = buckets.get(ym);
            if (acc != null) {
                acc.add(row.durationSeconds(), row.questionsAttempted(), row.questionsCorrect());
            }
        }

        List<EvolutionPointResponse> points = new ArrayList<>(EVOLUTION_MONTHS);
        for (Map.Entry<YearMonth, BucketAccumulator> entry : buckets.entrySet()) {
            YearMonth ym = entry.getKey();
            BucketAccumulator acc = entry.getValue();
            String label = PT_BR_MONTHS[ym.getMonthValue() - 1]
                    + "/"
                    + String.format("%02d", ym.getYear() % 100);
            points.add(new EvolutionPointResponse(
                    ym.toString(),
                    label,
                    ym.atDay(1),
                    ym.atEndOfMonth(),
                    Math.toIntExact(acc.durationSeconds / 60L),
                    toHours(acc.durationSeconds),
                    acc.questionsAttempted,
                    acc.questionsCorrect,
                    computeAccuracyOrNull(acc.questionsAttempted, acc.questionsCorrect)));
        }
        return points;
    }

    private List<SessionAnalyticsRow> fetchEvolutionRows(
            UUID userId, LocalDate endDate, Instant rangeEndExclusive) {
        LocalDate firstWeekStart = endDate
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                .minusWeeks(EVOLUTION_WEEKS - 1L);
        LocalDate firstMonthStart = YearMonth.from(endDate).minusMonths(EVOLUTION_MONTHS - 1L).atDay(1);
        LocalDate earliestStart = firstWeekStart.isBefore(firstMonthStart) ? firstWeekStart : firstMonthStart;
        return studySessionRepository.findAnalyticsRowsByUserIdAndFinishedAtBetween(
                userId,
                earliestStart.atStartOfDay(ZoneOffset.UTC).toInstant(),
                rangeEndExclusive);
    }

    private static BigDecimal computeAccuracyOrNull(long attempted, long correct) {
        if (attempted <= 0L) {
            return null;
        }
        return BigDecimal.valueOf(correct)
                .multiply(ONE_HUNDRED)
                .divide(BigDecimal.valueOf(attempted), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal toHours(long durationSeconds) {
        if (durationSeconds <= 0L) {
            return ZERO_TWO_DECIMALS;
        }
        return BigDecimal.valueOf(durationSeconds)
                .divide(SECONDS_PER_HOUR, 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal computePacePerHour(long totalQuestions, long totalDurationSeconds) {
        if (totalDurationSeconds <= 0L || totalQuestions <= 0L) {
            return ZERO_TWO_DECIMALS;
        }
        return BigDecimal.valueOf(totalQuestions)
                .multiply(SECONDS_PER_HOUR)
                .divide(BigDecimal.valueOf(totalDurationSeconds), 2, RoundingMode.HALF_UP);
    }

    private static final class BucketAccumulator {
        private long durationSeconds;
        private long questionsAttempted;
        private long questionsCorrect;

        private void add(int durationSeconds, int attempted, int correct) {
            this.durationSeconds += durationSeconds;
            this.questionsAttempted += attempted;
            this.questionsCorrect += correct;
        }
    }

    private static final class SubjectAccumulator {
        private final UUID subjectId;
        private final String subjectName;
        private final String subjectColorHex;
        private long questionsAttempted;
        private long questionsCorrect;

        private SubjectAccumulator(UUID subjectId, String subjectName, String subjectColorHex) {
            this.subjectId = subjectId;
            this.subjectName = subjectName;
            this.subjectColorHex = subjectColorHex;
        }

        private void addQuestions(int attempted, int correct) {
            this.questionsAttempted += attempted;
            this.questionsCorrect += correct;
        }

        private SubjectAccuracyResponse toResponse() {
            return new SubjectAccuracyResponse(
                    subjectId,
                    subjectName,
                    subjectColorHex,
                    questionsAttempted,
                    questionsCorrect,
                    computeAccuracyOrNull(questionsAttempted, questionsCorrect));
        }
    }
}
