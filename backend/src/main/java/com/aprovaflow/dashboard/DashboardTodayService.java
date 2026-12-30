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
                    student.getCurrentStreakDays());
        }

        StudyPlan plan = activePlan.get();
        NextCycleTopicResponse nextTopic = resolveNextCycleTopic(currentUserId, plan.getId());
        return new DashboardTodayResponse(
                true,
                plan.getId(),
                plan.getName(),
                nextTopic,
                dueReviewsCount,
                weeklyStudiedMinutes,
                student.getWeeklyGoalMinutes(),
                student.getCurrentStreakDays());
    }

    private NextCycleTopicResponse resolveNextCycleTopic(UUID currentUserId, UUID planId) {
        List<Subject> subjects = subjectRepository
                .findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(planId, currentUserId);
        if (subjects.isEmpty()) {
            return null;
        }

        List<Topic> pendingTopics = topicRepository.findPendingByPlanIdAndUserId(planId, currentUserId);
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
