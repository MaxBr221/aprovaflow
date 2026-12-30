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

        ReviewSchedule schedule = reviewEngineService.applySession(savedSession, now);

        LocalDate studyDateUtc = LocalDate.ofInstant(savedSession.getFinishedAt(), ZoneOffset.UTC);
        student.registerStudySession(studyDateUtc, now);
        User updatedStudent = userRepository.saveAndFlush(student);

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

        return new RecordedStudySessionResponse(
                StudySessionResponse.from(savedSession),
                ReviewScheduleSummary.from(schedule),
                updatedStudent.getCurrentStreakDays(),
                updatedStudent.getLastStudyDate(),
                fatigueAlert);
    }

    @Transactional(readOnly = true)
    public List<StudySessionResponse> list(UUID currentUserId) {
        List<StudySession> sessions = planLimitsPolicy.resolveSessionHistoryCutoff(currentUserId)
                .map(cutoff -> studySessionRepository
                        .findAllByUserIdAndFinishedAtGreaterThanEqualOrderByFinishedAtDescIdDesc(
                                currentUserId, cutoff))
                .orElseGet(() -> studySessionRepository
                        .findAllByUserIdOrderByFinishedAtDescIdDesc(currentUserId));
        return sessions.stream()
                .map(StudySessionResponse::from)
                .toList();
    }
}
