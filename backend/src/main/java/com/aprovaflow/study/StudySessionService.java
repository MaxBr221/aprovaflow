package com.aprovaflow.study;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.user.PlanLimitsPolicy;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudySessionService {

    private static final String TOPIC_NOT_FOUND = "Tópico não encontrado.";
    private static final String SESSION_NOT_FOUND = "Sessão de estudo não encontrada.";
    private static final String USER_NOT_FOUND = "Estudante não encontrado.";
    private static final long FATIGUE_LOOKBACK_SECONDS = 30L * 86_400L;

    private final TopicRepository topicRepository;
    private final UserRepository userRepository;
    private final StudySessionRepository studySessionRepository;
    private final ReviewEngineService reviewEngineService;
    private final FatigueThermometerService fatigueThermometerService;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final Clock clock;

    public StudySessionService(
            TopicRepository topicRepository,
            UserRepository userRepository,
            StudySessionRepository studySessionRepository,
            ReviewEngineService reviewEngineService,
            FatigueThermometerService fatigueThermometerService,
            PlanLimitsPolicy planLimitsPolicy,
            Clock clock) {
        this.topicRepository = topicRepository;
        this.userRepository = userRepository;
        this.studySessionRepository = studySessionRepository;
        this.reviewEngineService = reviewEngineService;
        this.fatigueThermometerService = fatigueThermometerService;
        this.planLimitsPolicy = planLimitsPolicy;
        this.clock = clock;
    }

    @Transactional
    public RecordedStudySessionResponse record(UUID currentUserId, RecordStudySessionRequest request) {
        if (request == null) {
            throw new BusinessRuleException("Os dados da sessão de estudo são obrigatórios.");
        }

        UserOwnedResources.requireOwned(
                topicRepository.findByIdAndUserId(request.topicId(), currentUserId),
                TOPIC_NOT_FOUND);

        User student = UserOwnedResources.requireOwned(
                userRepository.findById(currentUserId),
                USER_NOT_FOUND);

        Instant now = clock.instant();
        Instant finishedAt = request.finishedAt() != null ? request.finishedAt() : now;
        Instant startedAt = request.startedAt() != null
                ? request.startedAt()
                : finishedAt.minusSeconds(request.durationSeconds());

        StudySession session = StudySession.record(
                request.topicId(),
                currentUserId,
                request.studyType(),
                request.durationSeconds(),
                request.questionsAttempted(),
                request.questionsCorrect(),
                startedAt,
                finishedAt,
                now);
        StudySession savedSession = studySessionRepository.saveAndFlush(session);

        LocalDate studyDateUtc = LocalDate.ofInstant(savedSession.getFinishedAt(), ZoneOffset.UTC);
        boolean retroactiveSession =
                student.getLastStudyDate() != null && studyDateUtc.isBefore(student.getLastStudyDate());

        ReviewSchedule schedule = retroactiveSession
                ? recalculateTopicSchedule(currentUserId, request.topicId(), now)
                : reviewEngineService.applySession(savedSession, now);

        student.registerStudySession(studyDateUtc, now);
        User updatedStudent = userRepository.saveAndFlush(student);

        return buildRecordedResponse(currentUserId, savedSession, schedule, updatedStudent);
    }

    @Transactional(readOnly = true)
    public List<StudySessionResponse> list(UUID currentUserId) {
        Instant fromInclusive = planLimitsPolicy.resolveSessionHistoryCutoff(currentUserId)
                .orElse(Instant.EPOCH);
        return studySessionRepository.findSessionHistoryRowsByUserIdFrom(currentUserId, fromInclusive);
    }

    @Transactional
    public RecordedStudySessionResponse update(
            UUID currentUserId, UUID sessionId, UpdateStudySessionRequest request) {
        if (request == null || isEmptyUpdate(request)) {
            throw new BusinessRuleException("Informe ao menos um campo para atualizar a sessão.");
        }

        StudySession existing = UserOwnedResources.requireOwned(
                studySessionRepository.findByIdAndUserId(sessionId, currentUserId),
                SESSION_NOT_FOUND);

        planLimitsPolicy.requireSessionMutationAllowed(currentUserId, existing.getFinishedAt());

        UUID previousTopicId = existing.getTopicId();
        UUID resolvedTopicId = request.topicId() != null ? request.topicId() : previousTopicId;
        if (!resolvedTopicId.equals(previousTopicId)) {
            UserOwnedResources.requireOwned(
                    topicRepository.findByIdAndUserId(resolvedTopicId, currentUserId),
                    TOPIC_NOT_FOUND);
        }

        if (request.finishedAt() != null) {
            planLimitsPolicy.requireSessionMutationAllowed(currentUserId, request.finishedAt());
        }

        existing.applyUpdate(
                request.topicId(),
                request.studyType(),
                request.durationSeconds(),
                request.questionsAttempted(),
                request.questionsCorrect(),
                request.startedAt(),
                request.finishedAt());
        StudySession savedSession = studySessionRepository.saveAndFlush(existing);

        Instant now = clock.instant();
        if (!previousTopicId.equals(resolvedTopicId)) {
            recalculateTopicSchedule(currentUserId, previousTopicId, now);
        }
        ReviewSchedule currentSchedule = recalculateTopicSchedule(currentUserId, resolvedTopicId, now);

        User student = UserOwnedResources.requireOwned(
                userRepository.findById(currentUserId),
                USER_NOT_FOUND);
        User updatedStudent = recalculateUserStreak(student, currentUserId, now);

        return buildRecordedResponse(currentUserId, savedSession, currentSchedule, updatedStudent);
    }

    @Transactional
    public DeletedStudySessionResponse delete(UUID currentUserId, UUID sessionId) {
        StudySession existing = UserOwnedResources.requireOwned(
                studySessionRepository.findByIdAndUserId(sessionId, currentUserId),
                SESSION_NOT_FOUND);

        planLimitsPolicy.requireSessionMutationAllowed(currentUserId, existing.getFinishedAt());

        UUID affectedTopicId = existing.getTopicId();
        studySessionRepository.delete(existing);
        studySessionRepository.flush();

        Instant now = clock.instant();
        recalculateTopicSchedule(currentUserId, affectedTopicId, now);

        User student = UserOwnedResources.requireOwned(
                userRepository.findById(currentUserId),
                USER_NOT_FOUND);
        User updatedStudent = recalculateUserStreak(student, currentUserId, now);

        return new DeletedStudySessionResponse(
                sessionId,
                updatedStudent.getCurrentStreakDays(),
                updatedStudent.getLastStudyDate());
    }

    private ReviewSchedule recalculateTopicSchedule(UUID userId, UUID topicId, Instant now) {
        List<StudySession> remainingForTopic = studySessionRepository
                .findAllByTopicIdAndUserIdOrderByFinishedAtAscCreatedAtAscIdAsc(topicId, userId);
        return reviewEngineService
                .recalculateTopicSchedule(userId, topicId, remainingForTopic, now)
                .orElse(null);
    }

    private User recalculateUserStreak(User student, UUID userId, Instant now) {
        List<LocalDate> remainingDatesUtc = studySessionRepository
                .findAllByUserIdOrderByFinishedAtDescIdDesc(userId)
                .stream()
                .map(item -> LocalDate.ofInstant(item.getFinishedAt(), ZoneOffset.UTC))
                .toList();
        student.recalculateStudyStreak(remainingDatesUtc, now);
        return userRepository.saveAndFlush(student);
    }

    private RecordedStudySessionResponse buildRecordedResponse(
            UUID currentUserId,
            StudySession savedSession,
            ReviewSchedule schedule,
            User updatedStudent) {
        Instant fatigueCutoff = savedSession.getFinishedAt().minusSeconds(FATIGUE_LOOKBACK_SECONDS);
        List<FatigueSessionSample> fatigueSamples = studySessionRepository
                .findAllByUserIdAndFinishedAtGreaterThanEqualOrderByFinishedAtDescIdDesc(
                        currentUserId, fatigueCutoff)
                .stream()
                .filter(item -> !item.getFinishedAt().isAfter(savedSession.getFinishedAt()))
                .map(item -> new FatigueSessionSample(
                        item.getDurationSeconds(),
                        item.getQuestionsAttempted(),
                        item.getQuestionsCorrect(),
                        item.getStartedAt(),
                        item.getFinishedAt()))
                .toList();

        FatigueAlertResponse fatigueAlert = fatigueThermometerService.evaluateLatestSession(fatigueSamples);
        StudySessionResponse sessionResponse = studySessionRepository
                .findSessionHistoryRowByIdAndUserId(savedSession.getId(), currentUserId)
                .orElseGet(() -> StudySessionResponse.from(savedSession));

        return new RecordedStudySessionResponse(
                sessionResponse,
                ReviewScheduleSummary.from(schedule),
                updatedStudent.getCurrentStreakDays(),
                updatedStudent.getLastStudyDate(),
                fatigueAlert);
    }

    private static boolean isEmptyUpdate(UpdateStudySessionRequest request) {
        return request.topicId() == null
                && request.studyType() == null
                && request.durationSeconds() == null
                && request.questionsAttempted() == null
                && request.questionsCorrect() == null
                && request.startedAt() == null
                && request.finishedAt() == null;
    }
}
