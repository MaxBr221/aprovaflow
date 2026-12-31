package com.aprovaflow.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.common.exception.ResourceNotFoundException;
import com.aprovaflow.plan.Topic;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.user.PlanLimitsPolicy;
import com.aprovaflow.user.PlanType;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class StudySessionServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-28T17:00:00Z");
    private static final String BCRYPT_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final Map<UUID, User> usersStore = new LinkedHashMap<>();
    private final Map<UUID, Topic> topicsStore = new LinkedHashMap<>();
    private final List<StudySession> sessionsStore = new ArrayList<>();
    private final Map<UUID, ReviewSchedule> schedulesByTopicStore = new LinkedHashMap<>();

    private final TopicRepository topicRepository = mock(TopicRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final StudySessionRepository studySessionRepository = mock(StudySessionRepository.class);
    private final ReviewScheduleRepository reviewScheduleRepository = mock(ReviewScheduleRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private StudySessionService service;
    private User studentA;
    private User studentB;
    private Topic topicA;
    private Topic topicA2;
    private Topic topicB;

    @BeforeEach
    void setUp() {
        usersStore.clear();
        topicsStore.clear();
        sessionsStore.clear();
        schedulesByTopicStore.clear();

        studentA = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW.minusSeconds(86400));
        studentB = User.createLocal("Bruno", "bruno@example.com", BCRYPT_HASH, NOW.minusSeconds(86400));
        usersStore.put(studentA.getId(), studentA);
        usersStore.put(studentB.getId(), studentB);

        topicA = Topic.create(UUID.randomUUID(), studentA.getId(), "Atos Administrativos", null, 0, NOW);
        topicA2 = Topic.create(UUID.randomUUID(), studentA.getId(), "Poderes Administrativos", null, 1, NOW);
        topicB = Topic.create(UUID.randomUUID(), studentB.getId(), "Inquérito Policial", null, 0, NOW);
        topicsStore.put(topicA.getId(), topicA);
        topicsStore.put(topicA2.getId(), topicA2);
        topicsStore.put(topicB.getId(), topicB);

        when(topicRepository.findByIdAndUserId(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID topicId = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return Optional.ofNullable(topicsStore.get(topicId))
                            .filter(t -> t.getUserId().equals(userId));
                });

        when(userRepository.findById(any(UUID.class)))
                .thenAnswer(inv -> Optional.ofNullable(usersStore.get(inv.getArgument(0))));
        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(inv -> {
                    User u = inv.getArgument(0);
                    usersStore.put(u.getId(), u);
                    return u;
                });

        when(studySessionRepository.saveAndFlush(any(StudySession.class)))
                .thenAnswer(inv -> {
                    StudySession s = inv.getArgument(0);
                    sessionsStore.removeIf(item -> item.getId().equals(s.getId()));
                    sessionsStore.add(s);
                    return s;
                });
        when(studySessionRepository.findByIdAndUserId(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID id = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return sessionsStore.stream()
                            .filter(s -> s.getId().equals(id) && s.getUserId().equals(userId))
                            .findFirst();
                });
        doAnswer(inv -> {
            StudySession s = inv.getArgument(0);
            sessionsStore.removeIf(item -> item.getId().equals(s.getId()));
            return null;
        }).when(studySessionRepository).delete(any(StudySession.class));
        when(studySessionRepository
                .findAllByTopicIdAndUserIdOrderByFinishedAtAscCreatedAtAscIdAsc(
                        any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID topicId = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return sessionsStore.stream()
                            .filter(s -> s.getTopicId().equals(topicId) && s.getUserId().equals(userId))
                            .sorted(Comparator.comparing(StudySession::getFinishedAt)
                                    .thenComparing(StudySession::getCreatedAt)
                                    .thenComparing(StudySession::getId))
                            .toList();
                });
        when(studySessionRepository.findAllByUserIdOrderByFinishedAtDescIdDesc(any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID userId = inv.getArgument(0);
                    return sessionsStore.stream()
                            .filter(s -> s.getUserId().equals(userId))
                            .sorted(Comparator.comparing(StudySession::getFinishedAt).reversed()
                                    .thenComparing(StudySession::getId, Comparator.reverseOrder()))
                            .toList();
                });
        when(studySessionRepository
                .findAllByUserIdAndFinishedAtGreaterThanEqualOrderByFinishedAtDescIdDesc(
                        any(UUID.class), any(Instant.class)))
                .thenAnswer(inv -> {
                    UUID userId = inv.getArgument(0);
                    Instant cutoff = inv.getArgument(1);
                    return sessionsStore.stream()
                            .filter(s -> s.getUserId().equals(userId) && !s.getFinishedAt().isBefore(cutoff))
                            .sorted(Comparator.comparing(StudySession::getFinishedAt).reversed()
                                    .thenComparing(StudySession::getId, Comparator.reverseOrder()))
                            .toList();
                });
        when(studySessionRepository.findSessionHistoryRowsByUserIdFrom(any(UUID.class), any(Instant.class)))
                .thenAnswer(inv -> {
                    UUID userId = inv.getArgument(0);
                    Instant cutoff = inv.getArgument(1);
                    return sessionsStore.stream()
                            .filter(s -> s.getUserId().equals(userId) && !s.getFinishedAt().isBefore(cutoff))
                            .sorted(Comparator.comparing(StudySession::getFinishedAt).reversed()
                                    .thenComparing(StudySession::getId, Comparator.reverseOrder()))
                            .map(StudySessionResponse::from)
                            .toList();
                });
        when(studySessionRepository.findSessionHistoryRowByIdAndUserId(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID sessionId = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return sessionsStore.stream()
                            .filter(s -> s.getId().equals(sessionId) && s.getUserId().equals(userId))
                            .findFirst()
                            .map(StudySessionResponse::from);
                });

        when(reviewScheduleRepository.findByTopicIdAndUserId(any(UUID.class), any(UUID.class)))
                .thenAnswer(inv -> {
                    UUID topicId = inv.getArgument(0);
                    UUID userId = inv.getArgument(1);
                    return Optional.ofNullable(schedulesByTopicStore.get(topicId))
                            .filter(r -> r.getUserId().equals(userId));
                });
        when(reviewScheduleRepository.saveAndFlush(any(ReviewSchedule.class)))
                .thenAnswer(inv -> {
                    ReviewSchedule r = inv.getArgument(0);
                    schedulesByTopicStore.put(r.getTopicId(), r);
                    return r;
                });
        doAnswer(inv -> {
            UUID topicId = inv.getArgument(0);
            UUID userId = inv.getArgument(1);
            ReviewSchedule existing = schedulesByTopicStore.get(topicId);
            if (existing != null && existing.getUserId().equals(userId)) {
                schedulesByTopicStore.remove(topicId);
            }
            return null;
        }).when(reviewScheduleRepository).deleteByTopicIdAndUserId(any(UUID.class), any(UUID.class));

        ReviewEngineService reviewEngineService = new ReviewEngineService(reviewScheduleRepository);
        PlanLimitsPolicy planLimitsPolicy = new PlanLimitsPolicy(userRepository, clock);
        service = new StudySessionService(
                topicRepository,
                userRepository,
                studySessionRepository,
                reviewEngineService,
                new FatigueThermometerService(),
                planLimitsPolicy,
                clock);
    }

    @Test
    void recordsSessionUpdatesReviewScheduleAndCalculatesStreakTransitionsAcrossDays() {
        // 1. Primeira sessão em 2026-12-20 (70% -> ATTENTION +7d, streak = 1)
        Instant day1Finish = Instant.parse("2026-12-20T18:00:00Z");
        RecordedStudySessionResponse day1 = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(),
                        StudyType.QUESTIONS,
                        1800,
                        10,
                        7,
                        day1Finish.minusSeconds(1800),
                        day1Finish));

        assertThat(day1.session().accuracyRate()).isEqualByComparingTo("70.00");
        assertThat(day1.reviewSchedule().status()).isEqualTo(ReviewStatus.ATTENTION);
        assertThat(day1.reviewSchedule().nextReviewDate()).isEqualTo(LocalDate.of(2026, 12, 27));
        assertThat(day1.currentStreakDays()).isEqualTo(1);
        assertThat(day1.lastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 20));

        // 2. Segunda sessão no MESMO dia (2026-12-20) -> mantém streak = 1
        Instant day1Evening = Instant.parse("2026-12-20T22:00:00Z");
        RecordedStudySessionResponse sameDay = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(),
                        StudyType.QUESTIONS,
                        1200,
                        10,
                        9,
                        day1Evening.minusSeconds(1200),
                        day1Evening));

        assertThat(sameDay.currentStreakDays()).isEqualTo(1);
        assertThat(sameDay.reviewSchedule().status()).isEqualTo(ReviewStatus.MASTERED);

        // 3. Dia seguinte consecutivo (+1d: 2026-12-21) -> incrementa streak = 2
        Instant day2Finish = Instant.parse("2026-12-21T09:00:00Z");
        RecordedStudySessionResponse day2 = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(),
                        StudyType.REVIEW,
                        900,
                        0,
                        0,
                        null,
                        day2Finish));

        assertThat(day2.session().startedAt()).isEqualTo(day2Finish.minusSeconds(900));
        assertThat(day2.currentStreakDays()).isEqualTo(2);
        assertThat(day2.lastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 21));

        // 4. Sessão retroativa (2026-12-19 < lastStudyDate) -> preserva streak = 2 e lastStudyDate = 2026-12-21
        Instant retroactive = Instant.parse("2026-12-19T12:00:00Z");
        RecordedStudySessionResponse backfilled = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(),
                        StudyType.LAW,
                        600,
                        0,
                        0,
                        null,
                        retroactive));

        assertThat(backfilled.currentStreakDays()).isEqualTo(2);
        assertThat(backfilled.lastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 21));

        // 5. Intervalo >= 2 dias (sem timestamps explícitos -> usa clock.instant() = 2026-12-28) -> reinicia streak = 1
        RecordedStudySessionResponse afterGap = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(),
                        StudyType.QUESTIONS,
                        1500,
                        10,
                        5,
                        null,
                        null));

        assertThat(afterGap.session().finishedAt()).isEqualTo(NOW);
        assertThat(afterGap.session().startedAt()).isEqualTo(NOW.minusSeconds(1500));
        assertThat(afterGap.reviewSchedule().status()).isEqualTo(ReviewStatus.CRITICAL);
        assertThat(afterGap.currentStreakDays()).isEqualTo(1);
        assertThat(afterGap.lastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 28));

        // No plano FREE lista apenas janela de 7 dias; no PRO retorna histórico completo ordenado
        assertThat(service.list(studentA.getId())).hasSize(1);

        studentA.updatePlanType(PlanType.PRO, NOW);
        List<StudySessionResponse> listed = service.list(studentA.getId());
        assertThat(listed).hasSize(5);
        assertThat(listed.getFirst().finishedAt()).isEqualTo(NOW);
        assertThat(listed.getLast().finishedAt()).isEqualTo(retroactive);
    }

    @Test
    void rejectsForeignTopicWith404AndInvalidMetricsWith422WithoutSideEffects() {
        assertThatThrownBy(() -> service.record(
                studentB.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(),
                        StudyType.QUESTIONS,
                        600,
                        5,
                        4,
                        null,
                        null)))
                .isInstanceOf(ResourceNotFoundException.class);

        assertThatThrownBy(() -> service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(),
                        StudyType.QUESTIONS,
                        600,
                        5,
                        6,
                        null,
                        null)))
                .isInstanceOf(BusinessRuleException.class);

        verify(studySessionRepository, never()).saveAndFlush(any());
        verify(reviewScheduleRepository, never()).saveAndFlush(any());
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void triggersFatigueAlertWhenContinuousBlockDropsAccuracy() {
        Instant s1End = Instant.parse("2026-12-28T13:35:00Z");
        RecordedStudySessionResponse first = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(),
                        StudyType.QUESTIONS,
                        2100,
                        20,
                        18,
                        s1End.minusSeconds(2100),
                        s1End));
        assertThat(first.fatigueAlert()).isNull();

        Instant s2End = Instant.parse("2026-12-28T14:20:00Z");
        RecordedStudySessionResponse second = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(),
                        StudyType.QUESTIONS,
                        2100,
                        15,
                        9,
                        s2End.minusSeconds(2100),
                        s2End));

        assertThat(second.fatigueAlert()).isNotNull();
        assertThat(second.fatigueAlert().level()).isEqualTo(FatigueLevel.HIGH_FATIGUE);
        assertThat(second.fatigueAlert().continuousMinutes()).isEqualTo(70L);
        assertThat(second.fatigueAlert().accuracyDropPoints()).isEqualByComparingTo("30.00");
    }

    @Test
    void updatesSessionRecalculatingReviewSchedulesForOldAndNewTopicsAndStreak() {
        studentA.updatePlanType(PlanType.PRO, NOW);
        Instant day1 = Instant.parse("2026-12-26T14:00:00Z");
        Instant day2 = Instant.parse("2026-12-27T14:00:00Z");

        RecordedStudySessionResponse first = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(), StudyType.QUESTIONS, 1800, 10, 4, day1.minusSeconds(1800), day1));
        RecordedStudySessionResponse second = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(), StudyType.REVIEW, 1200, 0, 0, day2.minusSeconds(1200), day2));
        assertThat(second.currentStreakDays()).isEqualTo(2);

        // Atualiza sessão 1 movendo para topicA2 com 90% e data 2026-12-28 (streak continua 2: 27 e 28!)
        Instant day3 = Instant.parse("2026-12-28T14:00:00Z");
        RecordedStudySessionResponse updated = service.update(
                studentA.getId(),
                first.session().id(),
                new UpdateStudySessionRequest(
                        topicA2.getId(), StudyType.QUESTIONS, 2400, 10, 9, day3.minusSeconds(2400), day3));

        assertThat(updated.session().topicId()).isEqualTo(topicA2.getId());
        assertThat(updated.reviewSchedule().topicId()).isEqualTo(topicA2.getId());
        assertThat(updated.reviewSchedule().status()).isEqualTo(ReviewStatus.MASTERED);
        assertThat(updated.reviewSchedule().accuracyRate()).isEqualByComparingTo("90.00");
        assertThat(updated.currentStreakDays()).isEqualTo(2);
        assertThat(updated.lastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 28));

        // Tópico antigo (topicA) ainda possui sessão 2 (0/0 questões), agora sem histórico prévio de acerto -> null
        ReviewSchedule oldTopicSchedule = schedulesByTopicStore.get(topicA.getId());
        assertThat(oldTopicSchedule).isNotNull();
        assertThat(oldTopicSchedule.getAccuracyRate()).isNull();
        assertThat(oldTopicSchedule.getStatus()).isEqualTo(ReviewStatus.ATTENTION);

        // Editar apenas durationSeconds ajusta startedAt para manter finishedAt - startedAt consistente
        RecordedStudySessionResponse durationOnlyUpdated = service.update(
                studentA.getId(),
                first.session().id(),
                new UpdateStudySessionRequest(null, null, 3000, null, null, null, null));

        assertThat(durationOnlyUpdated.session().durationSeconds()).isEqualTo(3000);
        assertThat(durationOnlyUpdated.session().finishedAt()).isEqualTo(day3);
        assertThat(durationOnlyUpdated.session().startedAt()).isEqualTo(day3.minusSeconds(3000));
    }

    @Test
    void deletesSessionReplayingRemainingReviewsRemovingEmptySchedulesAndRecalculatingStreak() {
        studentA.updatePlanType(PlanType.PRO, NOW);
        Instant d1 = Instant.parse("2026-12-25T15:00:00Z");
        Instant d2 = Instant.parse("2026-12-26T15:00:00Z");
        Instant d3 = Instant.parse("2026-12-27T15:00:00Z");

        RecordedStudySessionResponse s1 = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(), StudyType.QUESTIONS, 1200, 10, 9, d1.minusSeconds(1200), d1));
        RecordedStudySessionResponse s2 = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA2.getId(), StudyType.LAW, 900, 0, 0, d2.minusSeconds(900), d2));
        RecordedStudySessionResponse s3 = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(), StudyType.QUESTIONS, 1500, 10, 4, d3.minusSeconds(1500), d3));
        assertThat(s3.currentStreakDays()).isEqualTo(3);

        // Exclui dia do meio (s2 em topicA2): topicA2 fica sem sessões -> review_schedule removido; streak quebra para 1!
        DeletedStudySessionResponse delMiddle = service.delete(studentA.getId(), s2.session().id());
        assertThat(delMiddle.deletedSessionId()).isEqualTo(s2.session().id());
        assertThat(delMiddle.currentStreakDays()).isEqualTo(1);
        assertThat(delMiddle.lastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 27));
        assertThat(schedulesByTopicStore).doesNotContainKey(topicA2.getId());

        // Exclui última sessão do topicA (s3): topicA regride deterministicamente para s1 (MASTERED 90%, +30d de d1)
        DeletedStudySessionResponse delLatest = service.delete(studentA.getId(), s3.session().id());
        assertThat(delLatest.currentStreakDays()).isEqualTo(1);
        assertThat(delLatest.lastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 25));
        ReviewSchedule reverted = schedulesByTopicStore.get(topicA.getId());
        assertThat(reverted).isNotNull();
        assertThat(reverted.getStatus()).isEqualTo(ReviewStatus.MASTERED);
        assertThat(reverted.getAccuracyRate()).isEqualByComparingTo("90.00");
        assertThat(reverted.getNextReviewDate()).isEqualTo(LocalDate.of(2027, 1, 24));

        // Exclui última sessão restante (s1) -> streak = 0, lastStudyDate = null, schedule removido
        DeletedStudySessionResponse delAll = service.delete(studentA.getId(), s1.session().id());
        assertThat(delAll.currentStreakDays()).isZero();
        assertThat(delAll.lastStudyDate()).isNull();
        assertThat(schedulesByTopicStore).doesNotContainKey(topicA.getId());
    }

    @Test
    void rejectsForeignSessionMutationWith404AndOldFreePlanSessionWith422() {
        Instant oldFinished = NOW.minusSeconds(10L * 86400L);
        Instant recentFinished = NOW.minusSeconds(3600L);

        RecordedStudySessionResponse oldSession = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(), StudyType.LAW, 600, 0, 0, oldFinished.minusSeconds(600), oldFinished));
        RecordedStudySessionResponse recentSession = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(
                        topicA.getId(), StudyType.LAW, 600, 0, 0, recentFinished.minusSeconds(600), recentFinished));

        assertThatThrownBy(() -> service.update(
                studentB.getId(),
                recentSession.session().id(),
                new UpdateStudySessionRequest(null, StudyType.THEORY, 900, null, null, null, null)))
                .isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(studentB.getId(), recentSession.session().id()))
                .isInstanceOf(ResourceNotFoundException.class);

        // Plano Free bloqueia edição e exclusão fora da janela de 7 dias
        assertThatThrownBy(() -> service.update(
                studentA.getId(),
                oldSession.session().id(),
                new UpdateStudySessionRequest(null, StudyType.THEORY, 900, null, null, null, null)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("7 dias");
        assertThatThrownBy(() -> service.delete(studentA.getId(), oldSession.session().id()))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("7 dias");

        // Bloqueia também tentar retroagir uma sessão recente para fora da janela no Free
        assertThatThrownBy(() -> service.update(
                studentA.getId(),
                recentSession.session().id(),
                new UpdateStudySessionRequest(null, null, null, null, null, oldFinished.minusSeconds(600), oldFinished)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("7 dias");
    }

    @Test
    void preservesLatestStreakAndChronologicalReviewScheduleWhenRecordingRetroactiveManualSession() {
        Instant day26 = Instant.parse("2026-12-26T15:00:00Z");
        Instant day27 = Instant.parse("2026-12-27T15:00:00Z");
        Instant day28 = Instant.parse("2026-12-28T15:00:00Z");

        service.record(
                studentA.getId(),
                new RecordStudySessionRequest(topicA.getId(), StudyType.QUESTIONS, 1800, 10, 8, day26.minusSeconds(1800), day26));
        RecordedStudySessionResponse onDay28 = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(topicA.getId(), StudyType.QUESTIONS, 1800, 10, 9, day28.minusSeconds(1800), day28));
        assertThat(onDay28.currentStreakDays()).isEqualTo(1);
        assertThat(onDay28.reviewSchedule().status()).isEqualTo(ReviewStatus.MASTERED);

        // Registra manualmente sessão esquecida no dia 27/12 com baixa pontuação (30%) ->
        // preserva streak existente (1) e mantém a revisão mais recente (28/12 = MASTERED)
        RecordedStudySessionResponse retroactiveDay27 = service.record(
                studentA.getId(),
                new RecordStudySessionRequest(topicA.getId(), StudyType.QUESTIONS, 1800, 10, 3, day27.minusSeconds(1800), day27));

        assertThat(retroactiveDay27.currentStreakDays()).isEqualTo(1);
        assertThat(retroactiveDay27.lastStudyDate()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(retroactiveDay27.reviewSchedule().status()).isEqualTo(ReviewStatus.MASTERED);
    }
}
