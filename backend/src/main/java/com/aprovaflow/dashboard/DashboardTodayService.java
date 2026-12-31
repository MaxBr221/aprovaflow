package com.aprovaflow.dashboard;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.plan.StudyPlan;
import com.aprovaflow.plan.StudyPlanRepository;
import com.aprovaflow.plan.Subject;
import com.aprovaflow.plan.SubjectRepository;
import com.aprovaflow.plan.Topic;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.study.ReviewScheduleRepository;
import com.aprovaflow.study.StudySessionRepository;
import com.aprovaflow.user.User;
import com.aprovaflow.user.UserRepository;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DashboardTodayService {

    private static final String USER_NOT_FOUND = "Estudante não encontrado.";
    private static final int ESTIMATED_MINUTES_PER_TOPIC = 90;

    private final UserRepository userRepository;
    private final StudyPlanRepository studyPlanRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final StudySessionRepository studySessionRepository;
    private final ReviewScheduleRepository reviewScheduleRepository;
    private final Clock clock;

    public DashboardTodayService(
            UserRepository userRepository,
            StudyPlanRepository studyPlanRepository,
            SubjectRepository subjectRepository,
            TopicRepository topicRepository,
            StudySessionRepository studySessionRepository,
            ReviewScheduleRepository reviewScheduleRepository,
            Clock clock) {
        this.userRepository = userRepository;
        this.studyPlanRepository = studyPlanRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.studySessionRepository = studySessionRepository;
        this.reviewScheduleRepository = reviewScheduleRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DashboardTodayResponse getToday(UUID currentUserId) {
        User student = UserOwnedResources.requireOwned(
                userRepository.findById(currentUserId),
                USER_NOT_FOUND);

        LocalDate todayUtc = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        LocalDate mondayUtc = todayUtc.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Instant weekStart = mondayUtc.atStartOfDay(ZoneOffset.UTC).toInstant();
        Instant nextWeekStart = mondayUtc.plusWeeks(1).atStartOfDay(ZoneOffset.UTC).toInstant();

        long studiedSeconds = studySessionRepository.sumDurationSecondsBetween(
                currentUserId, weekStart, nextWeekStart);
        int weeklyStudiedMinutes = Math.toIntExact(studiedSeconds / 60L);
        long dueReviewsCount = reviewScheduleRepository
                .countByUserIdAndNextReviewDateLessThanEqual(currentUserId, todayUtc);

        Optional<StudyPlan> activePlan = studyPlanRepository.findByUserIdAndActiveTrue(currentUserId);
        if (activePlan.isEmpty()) {
            return new DashboardTodayResponse(
                    false,
                    null,
                    null,
                    null,
                    dueReviewsCount,
                    weeklyStudiedMinutes,
                    student.getWeeklyGoalMinutes(),
                    student.getCurrentStreakDays(),
                    null);
        }

        StudyPlan plan = activePlan.get();
        List<Topic> pendingTopics = topicRepository.findPendingByPlanIdAndUserId(plan.getId(), currentUserId);
        NextCycleTopicResponse nextTopic = resolveNextCycleTopic(currentUserId, plan.getId(), pendingTopics);
        ExamProjectionResponse examProjection = buildExamProjection(
                todayUtc,
                plan,
                student.getWeeklyGoalMinutes(),
                pendingTopics.size());
        return new DashboardTodayResponse(
                true,
                plan.getId(),
                plan.getName(),
                nextTopic,
                dueReviewsCount,
                weeklyStudiedMinutes,
                student.getWeeklyGoalMinutes(),
                student.getCurrentStreakDays(),
                examProjection);
    }

    private ExamProjectionResponse buildExamProjection(
            LocalDate todayUtc,
            StudyPlan plan,
            int weeklyGoalMinutes,
            long pendingCount) {
        long totalCount = Math.max(
                topicRepository.countTotalByPlanIdAndUserId(plan.getId(), plan.getUserId()),
                pendingCount);
        long completedCount = Math.max(0L, totalCount - pendingCount);
        long completionPct = totalCount == 0L ? 0L : Math.round((completedCount * 100.0) / totalCount);

        LocalDate examDate = plan.getExamDate();
        Long daysUntilExam = examDate != null ? ChronoUnit.DAYS.between(todayUtc, examDate) : null;

        if (totalCount == 0L) {
            return new ExamProjectionResponse(
                    examDate,
                    daysUntilExam,
                    0L,
                    0L,
                    0L,
                    0L,
                    null,
                    null,
                    null,
                    "NO_TOPICS");
        }

        if (pendingCount == 0L) {
            return new ExamProjectionResponse(
                    examDate,
                    daysUntilExam,
                    totalCount,
                    completedCount,
                    0L,
                    100L,
                    0,
                    todayUtc,
                    0,
                    "COMPLETED");
        }

        int safeWeeklyGoal = Math.max(60, weeklyGoalMinutes);
        long remainingMinutes = pendingCount * ESTIMATED_MINUTES_PER_TOPIC;
        int estimatedDays = (int) Math.max(1L, (long) Math.ceil((remainingMinutes * 7.0) / safeWeeklyGoal));
        LocalDate projectedDate = todayUtc.plusDays(estimatedDays);

        if (examDate == null || daysUntilExam == null) {
            return new ExamProjectionResponse(
                    null,
                    null,
                    totalCount,
                    completedCount,
                    pendingCount,
                    completionPct,
                    estimatedDays,
                    projectedDate,
                    null,
                    "NO_EXAM_DATE");
        }

        if (daysUntilExam < 0L) {
            return new ExamProjectionResponse(
                    examDate,
                    daysUntilExam,
                    totalCount,
                    completedCount,
                    pendingCount,
                    completionPct,
                    estimatedDays,
                    projectedDate,
                    null,
                    "EXAM_PASSED");
        }

        if (daysUntilExam == 0L) {
            return new ExamProjectionResponse(
                    examDate,
                    0L,
                    totalCount,
                    completedCount,
                    pendingCount,
                    completionPct,
                    estimatedDays,
                    projectedDate,
                    null,
                    "EXAM_TODAY");
        }

        int requiredWeekly = (int) Math.ceil((remainingMinutes * 7.0) / daysUntilExam);
        String paceStatus = !projectedDate.isAfter(examDate) ? "ON_TRACK" : "BEHIND";
        return new ExamProjectionResponse(
                examDate,
                daysUntilExam,
                totalCount,
                completedCount,
                pendingCount,
                completionPct,
                estimatedDays,
                projectedDate,
                requiredWeekly,
                paceStatus);
    }

    private NextCycleTopicResponse resolveNextCycleTopic(
            UUID currentUserId,
            UUID planId,
            List<Topic> pendingTopics) {
        List<Subject> subjects = subjectRepository
                .findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(planId, currentUserId);
        if (subjects.isEmpty()) {
            return null;
        }

        if (pendingTopics.isEmpty()) {
            return null;
        }

        Map<UUID, Topic> firstPendingBySubject = new LinkedHashMap<>();
        for (Topic topic : pendingTopics) {
            firstPendingBySubject.putIfAbsent(topic.getSubjectId(), topic);
        }

        UUID lastStudiedSubjectId = studySessionRepository
                .findStudiedSubjectIdsInPlanOrderByRecent(currentUserId, planId, PageRequest.of(0, 1))
                .stream()
                .findFirst()
                .orElse(null);

        int startIndex = 0;
        if (lastStudiedSubjectId != null) {
            for (int i = 0; i < subjects.size(); i++) {
                if (subjects.get(i).getId().equals(lastStudiedSubjectId)) {
                    startIndex = (i + 1) % subjects.size();
                    break;
                }
            }
        }

        for (int offset = 0; offset < subjects.size(); offset++) {
            Subject candidate = subjects.get((startIndex + offset) % subjects.size());
            Topic nextTopic = firstPendingBySubject.get(candidate.getId());
            if (nextTopic != null) {
                return new NextCycleTopicResponse(
                        nextTopic.getId(),
                        nextTopic.getName(),
                        candidate.getId(),
                        candidate.getName(),
                        candidate.getColorHex(),
                        nextTopic.getExternalQuestionsUrl());
            }
        }

        return null;
    }
}
