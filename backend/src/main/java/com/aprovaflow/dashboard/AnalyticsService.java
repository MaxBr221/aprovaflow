package com.aprovaflow.dashboard;

import com.aprovaflow.common.exception.BadRequestException;
import com.aprovaflow.study.FatigueSessionSample;
import com.aprovaflow.study.FatigueThermometerResponse;
import com.aprovaflow.study.FatigueThermometerService;
import com.aprovaflow.study.SessionAnalyticsRow;
import com.aprovaflow.study.StudySessionRepository;
import com.aprovaflow.study.StudyType;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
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
    private static final int MAX_DAILY_BUCKETS = 366;
    private static final long MAX_CUSTOM_WINDOW_DAYS = 3660L;
    private static final String[] PT_BR_MONTHS = {
        "jan", "fev", "mar", "abr", "mai", "jun",
        "jul", "ago", "set", "out", "nov", "dez"
    };
    private static final Map<StudyType, String> STUDY_TYPE_LABELS = Map.of(
            StudyType.THEORY, "Teoria",
            StudyType.REVIEW, "Revisão",
            StudyType.QUESTIONS, "Questões",
            StudyType.LAW, "Lei Seca");
    private static final List<HistogramBinSpec> HISTOGRAM_BINS = List.of(
            new HistogramBinSpec("UNDER_25", "< 25 min", 0, 25),
            new HistogramBinSpec("FROM_25_TO_44", "25–44 min", 25, 45),
            new HistogramBinSpec("FROM_45_TO_59", "45–59 min", 45, 60),
            new HistogramBinSpec("AT_LEAST_60", "60+ min", 60, null));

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
        return getAnalytics(currentUserId, rawRange, null, null, null);
    }

    @Transactional(readOnly = true)
    public AnalyticsResponse getAnalytics(
            UUID currentUserId,
            String rawRange,
            LocalDate requestedStartDate,
            LocalDate requestedEndDate,
            UUID requestedSubjectId) {
        AnalyticsRange range = AnalyticsRange.fromQueryParam(rawRange);
        LocalDate todayUtc = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        LocalDate[] window = resolveWindow(currentUserId, range, requestedStartDate, requestedEndDate, todayUtc);
        LocalDate startDate = window[0];
        LocalDate endDate = window[1];

        planLimitsPolicy.requireAnalyticsWindowAllowed(currentUserId, range, startDate, endDate, todayUtc);
        if (range != AnalyticsRange.ALL && range != AnalyticsRange.CUSTOM) {
            planLimitsPolicy.requireAnalyticsRangeAllowed(
                    currentUserId,
                    range.getDays(),
                    range.name().toLowerCase(Locale.ROOT));
        }

        Instant rangeStart = startDate.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant rangeEndExclusive = endDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        List<SessionAnalyticsRow> rows = studySessionRepository
                .findAnalyticsRowsByUserIdAndFinishedAtBetween(
                        currentUserId, rangeStart, rangeEndExclusive);

        long totalWindowDays = ChronoUnit.DAYS.between(startDate, endDate) + 1L;
        LocalDate dailyStart = totalWindowDays > MAX_DAILY_BUCKETS
                ? endDate.minusDays(MAX_DAILY_BUCKETS - 1L)
                : startDate;
        int dailyCount = (int) (ChronoUnit.DAYS.between(dailyStart, endDate) + 1L);

        Map<LocalDate, BucketAccumulator> dailyBuckets = new LinkedHashMap<>();
        for (int i = 0; i < dailyCount; i++) {
            dailyBuckets.put(dailyStart.plusDays(i), new BucketAccumulator());
        }

        Map<UUID, SubjectAccumulator> subjects = new LinkedHashMap<>();
        Map<UUID, TopicAccumulator> topics = new LinkedHashMap<>();
        EnumMap<StudyType, BucketAccumulator> studyTypeBuckets = new EnumMap<>(StudyType.class);
        for (StudyType type : StudyType.values()) {
            studyTypeBuckets.put(type, new BucketAccumulator());
        }
        List<BucketAccumulator> histogramBuckets = new ArrayList<>(HISTOGRAM_BINS.size());
        for (int i = 0; i < HISTOGRAM_BINS.size(); i++) {
            histogramBuckets.add(new BucketAccumulator());
        }

        long totalDurationSeconds = 0L;
        long totalQuestionsAttempted = 0L;
        long totalQuestionsCorrect = 0L;
        long totalSessions = rows.size();

        for (SessionAnalyticsRow row : rows) {
            totalDurationSeconds += row.durationSeconds();
            totalQuestionsAttempted += row.questionsAttempted();
            totalQuestionsCorrect += row.questionsCorrect();

            LocalDate studyDateUtc = LocalDate.ofInstant(row.finishedAt(), ZoneOffset.UTC);
            BucketAccumulator dayBucket = dailyBuckets.get(studyDateUtc);
            if (dayBucket != null) {
                dayBucket.add(row);
            }

            subjects.computeIfAbsent(
                    row.subjectId(),
                    ignored -> new SubjectAccumulator(
                            row.subjectId(),
                            row.subjectName(),
                            row.subjectColorHex()))
                    .totals
                    .add(row);

            if (row.topicId() != null
                    && (requestedSubjectId == null || requestedSubjectId.equals(row.subjectId()))) {
                topics.computeIfAbsent(
                        row.topicId(),
                        ignored -> new TopicAccumulator(
                                row.topicId(),
                                row.topicName(),
                                row.subjectId(),
                                row.subjectName()))
                        .totals
                        .add(row);
            }

            studyTypeBuckets.get(row.resolvedStudyType()).add(row);
            histogramBuckets.get(resolveHistogramBinIndex(row.durationSeconds())).add(row);
        }

        List<DailyStudyHoursResponse> dailyHours = buildDailyHours(dailyBuckets);
        List<SessionAnalyticsRow> evolutionRows =
                fetchEvolutionRows(currentUserId, endDate, rangeEndExclusive);
        List<EvolutionPointResponse> weeklyEvolution = buildWeeklyEvolution(evolutionRows, endDate);
        List<EvolutionPointResponse> monthlyEvolution = buildMonthlyEvolution(evolutionRows, endDate);

        List<SubjectAccuracyResponse> subjectAccuracy = buildSubjectAccuracy(subjects);
        List<SubjectStudyDistributionResponse> hoursBySubject =
                buildHoursBySubject(subjects, totalDurationSeconds);
        List<StudyTypeDistributionResponse> hoursByStudyType =
                buildHoursByStudyType(studyTypeBuckets, totalDurationSeconds);
        List<DurationHistogramBinResponse> durationHistogram =
                buildDurationHistogram(histogramBuckets, totalSessions);
        List<TimelineBucketResponse> stackedTimeline =
                buildStackedTimeline(rows, startDate, endDate, totalWindowDays);
        List<TopicStudyDistributionResponse> hoursByTopic = buildHoursByTopic(topics);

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
                hoursBySubject,
                hoursByStudyType,
                durationHistogram,
                fatigueThermometer,
                stackedTimeline,
                hoursByTopic);
    }

    private LocalDate[] resolveWindow(
            UUID userId,
            AnalyticsRange range,
            LocalDate requestedStartDate,
            LocalDate requestedEndDate,
            LocalDate todayUtc) {
        if (range == AnalyticsRange.ALL) {
            LocalDate earliest = studySessionRepository.findEarliestFinishedAtByUserId(userId)
                    .map(inst -> LocalDate.ofInstant(inst, ZoneOffset.UTC))
                    .orElse(todayUtc);
            LocalDate boundedStart = earliest.isAfter(todayUtc) ? todayUtc : earliest;
            return new LocalDate[] { boundedStart, todayUtc };
        }
        if (range == AnalyticsRange.CUSTOM) {
            if (requestedStartDate == null || requestedEndDate == null) {
                throw new BadRequestException(
                        "Informe startDate e endDate para o intervalo customizado.");
            }
            validateWindowDates(requestedStartDate, requestedEndDate);
            return new LocalDate[] { requestedStartDate, requestedEndDate };
        }
        if (requestedStartDate != null && requestedEndDate != null) {
            validateWindowDates(requestedStartDate, requestedEndDate);
            return new LocalDate[] { requestedStartDate, requestedEndDate };
        }
        return new LocalDate[] { todayUtc.minusDays(range.getDays() - 1L), todayUtc };
    }

    private static void validateWindowDates(LocalDate startDate, LocalDate endDate) {
        if (endDate.isBefore(startDate)) {
            throw new BadRequestException("A data final não pode ser anterior à data inicial.");
        }
        long days = ChronoUnit.DAYS.between(startDate, endDate) + 1L;
        if (days > MAX_CUSTOM_WINDOW_DAYS) {
            throw new BadRequestException(
                    "O intervalo máximo para consulta é de " + MAX_CUSTOM_WINDOW_DAYS + " dias.");
        }
    }

    private static List<TopicStudyDistributionResponse> buildHoursByTopic(
            Map<UUID, TopicAccumulator> topics) {
        long topicTotalSeconds = topics.values().stream()
                .mapToLong(acc -> acc.totals.durationSeconds)
                .sum();
        return topics.values().stream()
                .filter(acc -> acc.totals.durationSeconds > 0)
                .map(acc -> new TopicStudyDistributionResponse(
                        acc.topicId,
                        acc.topicName,
                        acc.subjectId,
                        acc.subjectName,
                        acc.totals.durationSeconds,
                        acc.totals.totalMinutes(),
                        toHours(acc.totals.durationSeconds),
                        computePercentage(acc.totals.durationSeconds, topicTotalSeconds),
                        acc.totals.sessionCount,
                        acc.totals.questionsAttempted,
                        acc.totals.questionsCorrect,
                        acc.totals.accuracyOrNull()))
                .sorted(Comparator.comparingLong(TopicStudyDistributionResponse::totalDurationSeconds)
                        .reversed()
                        .thenComparing(TopicStudyDistributionResponse::topicName))
                .toList();
    }

    private static List<TimelineBucketResponse> buildStackedTimeline(
            List<SessionAnalyticsRow> rows,
            LocalDate startDate,
            LocalDate endDate,
            long totalWindowDays) {
        List<TimelineSlot> slots = new ArrayList<>();
        if (totalWindowDays <= 14L) {
            for (LocalDate d = startDate; !d.isAfter(endDate); d = d.plusDays(1)) {
                String label = String.format("%02d/%02d", d.getDayOfMonth(), d.getMonthValue());
                slots.add(new TimelineSlot(d.toString(), label, d, d));
            }
        } else if (totalWindowDays <= 120L) {
            LocalDate cursor = startDate;
            while (!cursor.isAfter(endDate)) {
                LocalDate sunday = cursor.with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY));
                LocalDate bucketEnd = sunday.isAfter(endDate) ? endDate : sunday;
                String startLbl = String.format("%02d/%02d", cursor.getDayOfMonth(), cursor.getMonthValue());
                String endLbl = String.format("%02d/%02d", bucketEnd.getDayOfMonth(), bucketEnd.getMonthValue());
                String label = cursor.equals(bucketEnd) ? startLbl : startLbl + "-" + endLbl;
                slots.add(new TimelineSlot(cursor + "_" + bucketEnd, label, cursor, bucketEnd));
                cursor = bucketEnd.plusDays(1);
            }
        } else {
            YearMonth ym = YearMonth.from(startDate);
            YearMonth lastYm = YearMonth.from(endDate);
            while (!ym.isAfter(lastYm)) {
                LocalDate bucketStart = ym.atDay(1).isBefore(startDate) ? startDate : ym.atDay(1);
                LocalDate bucketEnd = ym.atEndOfMonth().isAfter(endDate) ? endDate : ym.atEndOfMonth();
                String label = PT_BR_MONTHS[ym.getMonthValue() - 1]
                        + "/"
                        + String.format("%02d", ym.getYear() % 100);
                slots.add(new TimelineSlot(ym.toString(), label, bucketStart, bucketEnd));
                ym = ym.plusMonths(1);
            }
        }

        List<TimelineBucketResponse> result = new ArrayList<>(slots.size());
        for (TimelineSlot slot : slots) {
            long totalDurationSeconds = 0L;
            Map<UUID, SubjectAccumulator> bySubject = new LinkedHashMap<>();
            for (SessionAnalyticsRow row : rows) {
                LocalDate studyDate = LocalDate.ofInstant(row.finishedAt(), ZoneOffset.UTC);
                if (!studyDate.isBefore(slot.startDate) && !studyDate.isAfter(slot.endDate)) {
                    totalDurationSeconds += row.durationSeconds();
                    bySubject.computeIfAbsent(
                            row.subjectId(),
                            ignored -> new SubjectAccumulator(
                                    row.subjectId(),
                                    row.subjectName(),
                                    row.subjectColorHex()))
                            .totals
                            .add(row);
                }
            }
            List<TimelineSubjectSegmentResponse> segments = bySubject.values().stream()
                    .filter(acc -> acc.totals.durationSeconds > 0)
                    .sorted(Comparator.comparingLong((SubjectAccumulator acc) -> acc.totals.durationSeconds)
                            .reversed()
                            .thenComparing(acc -> acc.subjectName))
                    .map(acc -> new TimelineSubjectSegmentResponse(
                            acc.subjectId,
                            acc.subjectName,
                            acc.subjectColorHex,
                            acc.totals.totalMinutes(),
                            toHours(acc.totals.durationSeconds)))
                    .toList();
            result.add(new TimelineBucketResponse(
                    slot.key,
                    slot.label,
                    slot.startDate,
                    slot.endDate,
                    Math.toIntExact(totalDurationSeconds / 60L),
                    toHours(totalDurationSeconds),
                    segments));
        }
        return result;
    }

    private record TimelineSlot(String key, String label, LocalDate startDate, LocalDate endDate) {}

    private static final class TopicAccumulator {
        private final UUID topicId;
        private final String topicName;
        private final UUID subjectId;
        private final String subjectName;
        private final BucketAccumulator totals = new BucketAccumulator();

        private TopicAccumulator(UUID topicId, String topicName, UUID subjectId, String subjectName) {
            this.topicId = topicId;
            this.topicName = topicName;
            this.subjectId = subjectId;
            this.subjectName = subjectName;
        }
    }

    private static List<DailyStudyHoursResponse> buildDailyHours(
            Map<LocalDate, BucketAccumulator> dailyBuckets) {
        List<DailyStudyHoursResponse> dailyHours = new ArrayList<>(dailyBuckets.size());
        for (Map.Entry<LocalDate, BucketAccumulator> entry : dailyBuckets.entrySet()) {
            BucketAccumulator acc = entry.getValue();
            dailyHours.add(new DailyStudyHoursResponse(
                    entry.getKey(),
                    acc.totalMinutes(),
                    toHours(acc.durationSeconds),
                    acc.questionsAttempted,
                    acc.questionsCorrect,
                    acc.accuracyOrNull()));
        }
        return dailyHours;
    }

    private static List<SubjectAccuracyResponse> buildSubjectAccuracy(
            Map<UUID, SubjectAccumulator> subjects) {
        return subjects.values().stream()
                .filter(acc -> acc.totals.questionsAttempted > 0)
                .map(acc -> new SubjectAccuracyResponse(
                        acc.subjectId,
                        acc.subjectName,
                        acc.subjectColorHex,
                        acc.totals.questionsAttempted,
                        acc.totals.questionsCorrect,
                        acc.totals.accuracyOrNull()))
                .sorted(Comparator.comparing(SubjectAccuracyResponse::accuracyRate)
                        .thenComparing(
                                Comparator.comparingLong(SubjectAccuracyResponse::questionsAttempted)
                                        .reversed())
                        .thenComparing(SubjectAccuracyResponse::subjectName))
                .toList();
    }

    private static List<SubjectStudyDistributionResponse> buildHoursBySubject(
            Map<UUID, SubjectAccumulator> subjects, long totalDurationSeconds) {
        return subjects.values().stream()
                .filter(acc -> acc.totals.durationSeconds > 0)
                .map(acc -> new SubjectStudyDistributionResponse(
                        acc.subjectId,
                        acc.subjectName,
                        acc.subjectColorHex,
                        acc.totals.durationSeconds,
                        acc.totals.totalMinutes(),
                        toHours(acc.totals.durationSeconds),
                        computePercentage(acc.totals.durationSeconds, totalDurationSeconds),
                        acc.totals.sessionCount,
                        acc.totals.questionsAttempted,
                        acc.totals.questionsCorrect,
                        acc.totals.accuracyOrNull()))
                .sorted(Comparator.comparingLong(SubjectStudyDistributionResponse::totalDurationSeconds)
                        .reversed()
                        .thenComparing(SubjectStudyDistributionResponse::subjectName))
                .toList();
    }

    private static List<StudyTypeDistributionResponse> buildHoursByStudyType(
            EnumMap<StudyType, BucketAccumulator> studyTypeBuckets, long totalDurationSeconds) {
        List<StudyTypeDistributionResponse> items = new ArrayList<>(StudyType.values().length);
        for (StudyType type : StudyType.values()) {
            BucketAccumulator acc = studyTypeBuckets.get(type);
            items.add(new StudyTypeDistributionResponse(
                    type,
                    STUDY_TYPE_LABELS.getOrDefault(type, type.name()),
                    acc.durationSeconds,
                    acc.totalMinutes(),
                    toHours(acc.durationSeconds),
                    computePercentage(acc.durationSeconds, totalDurationSeconds),
                    acc.sessionCount,
                    acc.questionsAttempted,
                    acc.questionsCorrect,
                    acc.accuracyOrNull()));
        }
        items.sort(Comparator.comparingLong(StudyTypeDistributionResponse::totalDurationSeconds)
                .reversed()
                .thenComparingInt(item -> item.studyType().ordinal()));
        return items;
    }

    private static List<DurationHistogramBinResponse> buildDurationHistogram(
            List<BucketAccumulator> buckets, long totalSessions) {
        List<DurationHistogramBinResponse> bins = new ArrayList<>(HISTOGRAM_BINS.size());
        for (int i = 0; i < HISTOGRAM_BINS.size(); i++) {
            HistogramBinSpec spec = HISTOGRAM_BINS.get(i);
            BucketAccumulator acc = buckets.get(i);
            bins.add(new DurationHistogramBinResponse(
                    spec.key,
                    spec.label,
                    spec.minMinutes,
                    spec.maxMinutesExclusive,
                    acc.sessionCount,
                    acc.durationSeconds,
                    toHours(acc.durationSeconds),
                    computePercentage(acc.sessionCount, totalSessions),
                    acc.accuracyOrNull()));
        }
        return bins;
    }

    private static int resolveHistogramBinIndex(int durationSeconds) {
        for (int i = 0; i < HISTOGRAM_BINS.size(); i++) {
            if (HISTOGRAM_BINS.get(i).matches(durationSeconds)) {
                return i;
            }
        }
        return HISTOGRAM_BINS.size() - 1;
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
                acc.add(row);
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
                    acc.totalMinutes(),
                    toHours(acc.durationSeconds),
                    acc.questionsAttempted,
                    acc.questionsCorrect,
                    acc.accuracyOrNull()));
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
                acc.add(row);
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
                    acc.totalMinutes(),
                    toHours(acc.durationSeconds),
                    acc.questionsAttempted,
                    acc.questionsCorrect,
                    acc.accuracyOrNull()));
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

    private static BigDecimal computePercentage(long part, long total) {
        if (total <= 0L || part <= 0L) {
            return ZERO_TWO_DECIMALS;
        }
        return BigDecimal.valueOf(part)
                .multiply(ONE_HUNDRED)
                .divide(BigDecimal.valueOf(total), 2, RoundingMode.HALF_UP);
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

    private record HistogramBinSpec(
            String key, String label, int minMinutes, Integer maxMinutesExclusive) {
        private boolean matches(int durationSeconds) {
            long minSeconds = minMinutes * 60L;
            if (durationSeconds < minSeconds) {
                return false;
            }
            return maxMinutesExclusive == null || durationSeconds < maxMinutesExclusive * 60L;
        }
    }

    private static final class BucketAccumulator {
        private long sessionCount;
        private long durationSeconds;
        private long questionsAttempted;
        private long questionsCorrect;

        private void add(SessionAnalyticsRow row) {
            this.sessionCount++;
            this.durationSeconds += row.durationSeconds();
            this.questionsAttempted += row.questionsAttempted();
            this.questionsCorrect += row.questionsCorrect();
        }

        private int totalMinutes() {
            return Math.toIntExact(durationSeconds / 60L);
        }

        private BigDecimal accuracyOrNull() {
            return computeAccuracyOrNull(questionsAttempted, questionsCorrect);
        }
    }

    private static final class SubjectAccumulator {
        private final UUID subjectId;
        private final String subjectName;
        private final String subjectColorHex;
        private final BucketAccumulator totals = new BucketAccumulator();

        private SubjectAccumulator(UUID subjectId, String subjectName, String subjectColorHex) {
            this.subjectId = subjectId;
            this.subjectName = subjectName;
            this.subjectColorHex = subjectColorHex;
        }
    }
}
