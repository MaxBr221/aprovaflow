package com.aprovaflow.dashboard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

@Tag("unit")
class DashboardTodayServiceTest {

    // 2026-12-30 é quarta-feira; segunda-feira da mesma semana ISO é 2026-12-28T00:00:00Z
    private static final Instant NOW = Instant.parse("2026-12-30T15:00:00Z");
    private static final LocalDate TODAY_UTC = LocalDate.of(2026, 12, 30);
    private static final Instant WEEK_START = Instant.parse("2026-12-28T00:00:00Z");
    private static final Instant NEXT_WEEK_START = Instant.parse("2027-01-04T00:00:00Z");
    private static final String BCRYPT_HASH = "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserRepository userRepository = mock(UserRepository.class);
    private final StudyPlanRepository studyPlanRepository = mock(StudyPlanRepository.class);
    private final SubjectRepository subjectRepository = mock(SubjectRepository.class);
    private final TopicRepository topicRepository = mock(TopicRepository.class);
    private final StudySessionRepository studySessionRepository = mock(StudySessionRepository.class);
    private final ReviewScheduleRepository reviewScheduleRepository = mock(ReviewScheduleRepository.class);
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private DashboardTodayService service;
    private User student;

    @BeforeEach
    void setUp() {
        student = User.createLocal("Ana", "ana@example.com", BCRYPT_HASH, NOW.minusSeconds(86400));
        student.updateProfile(null, 480, NOW.minusSeconds(3600));
        student.registerStudySession(TODAY_UTC.minusDays(1), NOW.minusSeconds(3600));
        student.registerStudySession(TODAY_UTC, NOW);

        when(userRepository.findById(student.getId())).thenReturn(Optional.of(student));
        when(reviewScheduleRepository.countByUserIdAndNextReviewDateLessThanEqual(student.getId(), TODAY_UTC))
                .thenReturn(3L);
        when(studySessionRepository.sumDurationSecondsBetween(student.getId(), WEEK_START, NEXT_WEEK_START))
                .thenReturn(7_550L); // 125 minutos completos

        service = new DashboardTodayService(
                userRepository,
                studyPlanRepository,
                subjectRepository,
                topicRepository,
                studySessionRepository,
                reviewScheduleRepository,
                clock);
    }

    @Test
    void returnsEmptyNextTopicWhenNoActivePlanExistsButPreservesReviewsGoalAndStreak() {
        when(studyPlanRepository.findByUserIdAndActiveTrue(student.getId()))
                .thenReturn(Optional.empty());

        DashboardTodayResponse response = service.getToday(student.getId());

        assertThat(response.hasActivePlan()).isFalse();
        assertThat(response.activePlanId()).isNull();
        assertThat(response.activePlanName()).isNull();
        assertThat(response.nextTopic()).isNull();
        assertThat(response.dueReviewsCount()).isEqualTo(3L);
        assertThat(response.weeklyStudiedMinutes()).isEqualTo(125);
        assertThat(response.weeklyGoalMinutes()).isEqualTo(480);
        assertThat(response.currentStreakDays()).isEqualTo(2);
        assertThat(response.examProjection()).isNull();
    }

    @Test
    void selectsFirstPendingTopicInitiallyAndRotatesThroughCycleWithWrapAroundAndSkippingCompleted() {
        StudyPlan plan = StudyPlan.create(student.getId(), "Polícia Federal", null, null, true, NOW);
        Subject s0 = Subject.create(plan.getId(), student.getId(), "Português", "#2563EB", 3, 0, NOW);
        Subject s1 = Subject.create(plan.getId(), student.getId(), "Constitucional", "#7C3AED", 3, 1, NOW);
        Subject s2 = Subject.create(plan.getId(), student.getId(), "Penal", "#DC2626", 3, 2, NOW);

        Topic t0 = Topic.create(s0.getId(), student.getId(), "Crase", "https://qc.com/crase", 0, NOW);
        Topic t2 = Topic.create(s2.getId(), student.getId(), "Teoria do Crime", "https://tec.com/crime", 0, NOW);

        when(studyPlanRepository.findByUserIdAndActiveTrue(student.getId())).thenReturn(Optional.of(plan));
        when(subjectRepository.findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(plan.getId(), student.getId()))
                .thenReturn(List.of(s0, s1, s2));
        // s1 não tem nenhum tópico pendente -> deve ser pulada na rotação
        when(topicRepository.findPendingByPlanIdAndUserId(plan.getId(), student.getId()))
                .thenReturn(List.of(t0, t2));

        // 1. Sem sessão prévia -> começa na primeira matéria com pendência (s0 -> Crase)
        when(studySessionRepository.findStudiedSubjectIdsInPlanOrderByRecent(
                eq(student.getId()), eq(plan.getId()), any(Pageable.class)))
                .thenReturn(List.of());

        DashboardTodayResponse initial = service.getToday(student.getId());
        assertThat(initial.hasActivePlan()).isTrue();
        assertThat(initial.activePlanId()).isEqualTo(plan.getId());
        assertThat(initial.activePlanName()).isEqualTo("Polícia Federal");
        assertThat(initial.nextTopic().topicId()).isEqualTo(t0.getId());
        assertThat(initial.nextTopic().subjectName()).isEqualTo("Português");
        assertThat(initial.nextTopic().externalQuestionsUrl()).isEqualTo("https://qc.com/crase");

        // 2. Última sessão foi em s0 -> pula s1 (sem pendências) e cai em s2 (Penal)
        when(studySessionRepository.findStudiedSubjectIdsInPlanOrderByRecent(
                eq(student.getId()), eq(plan.getId()), any(Pageable.class)))
                .thenReturn(List.of(s0.getId()));

        DashboardTodayResponse afterS0 = service.getToday(student.getId());
        assertThat(afterS0.nextTopic().topicId()).isEqualTo(t2.getId());
        assertThat(afterS0.nextTopic().subjectName()).isEqualTo("Penal");
        assertThat(afterS0.nextTopic().subjectColorHex()).isEqualTo("#DC2626");

        // 3. Última sessão foi em s2 (última do ciclo) -> wrap-around volta para s0 (Português)
        when(studySessionRepository.findStudiedSubjectIdsInPlanOrderByRecent(
                eq(student.getId()), eq(plan.getId()), any(Pageable.class)))
                .thenReturn(List.of(s2.getId()));

        DashboardTodayResponse wrapped = service.getToday(student.getId());
        assertThat(wrapped.nextTopic().topicId()).isEqualTo(t0.getId());
    }

    @Test
    void computesDeterministicExamProjectionBasedOnRemainingTopicsGoalAndExamDate() {
        // student.weeklyGoalMinutes = 480 (8h/sem). 10 tópicos pendentes * 90min = 900min (~15h) -> ceil(900*7/480) = 14 dias.
        LocalDate comfortableExamDate = TODAY_UTC.plusDays(30);
        StudyPlan planOnTrack = StudyPlan.create(student.getId(), "INSS", null, comfortableExamDate, true, NOW);
        Subject subject = Subject.create(planOnTrack.getId(), student.getId(), "Previdenciário", "#2563EB", 3, 0, NOW);
        List<Topic> pending10 = java.util.stream.IntStream.range(0, 10)
                .mapToObj(i -> Topic.create(subject.getId(), student.getId(), "Tópico " + i, null, i, NOW))
                .toList();

        when(studyPlanRepository.findByUserIdAndActiveTrue(student.getId())).thenReturn(Optional.of(planOnTrack));
        when(subjectRepository.findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(planOnTrack.getId(), student.getId()))
                .thenReturn(List.of(subject));
        when(topicRepository.countTotalByPlanIdAndUserId(planOnTrack.getId(), student.getId())).thenReturn(20L);
        when(topicRepository.findPendingByPlanIdAndUserId(planOnTrack.getId(), student.getId())).thenReturn(pending10);

        DashboardTodayResponse onTrack = service.getToday(student.getId());
        assertThat(onTrack.examProjection()).isNotNull();
        assertThat(onTrack.examProjection().examDate()).isEqualTo(comfortableExamDate);
        assertThat(onTrack.examProjection().daysUntilExam()).isEqualTo(30L);
        assertThat(onTrack.examProjection().totalTopicsCount()).isEqualTo(20L);
        assertThat(onTrack.examProjection().completedTopicsCount()).isEqualTo(10L);
        assertThat(onTrack.examProjection().pendingTopicsCount()).isEqualTo(10L);
        assertThat(onTrack.examProjection().completionPercentage()).isEqualTo(50L);
        assertThat(onTrack.examProjection().estimatedDaysToFinish()).isEqualTo(14);
        assertThat(onTrack.examProjection().projectedCompletionDate()).isEqualTo(TODAY_UTC.plusDays(14));
        assertThat(onTrack.examProjection().paceStatus()).isEqualTo("ON_TRACK");
        assertThat(onTrack.examProjection().requiredMinutesPerWeek()).isEqualTo(210);

        // Quando a prova está em 7 dias: ritmo exige ceil(900*7/7) = 900 min/sem (> 480 atual) -> BEHIND
        LocalDate tightExamDate = TODAY_UTC.plusDays(7);
        StudyPlan planBehind = StudyPlan.create(student.getId(), "PF", null, tightExamDate, true, NOW);
        when(studyPlanRepository.findByUserIdAndActiveTrue(student.getId())).thenReturn(Optional.of(planBehind));
        when(subjectRepository.findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(planBehind.getId(), student.getId()))
                .thenReturn(List.of(subject));
        when(topicRepository.countTotalByPlanIdAndUserId(planBehind.getId(), student.getId())).thenReturn(20L);
        when(topicRepository.findPendingByPlanIdAndUserId(planBehind.getId(), student.getId())).thenReturn(pending10);

        DashboardTodayResponse behind = service.getToday(student.getId());
        assertThat(behind.examProjection().paceStatus()).isEqualTo("BEHIND");
        assertThat(behind.examProjection().requiredMinutesPerWeek()).isEqualTo(900);

        // Quando todos os tópicos foram concluídos -> COMPLETED
        when(topicRepository.findPendingByPlanIdAndUserId(planBehind.getId(), student.getId())).thenReturn(List.of());
        DashboardTodayResponse completed = service.getToday(student.getId());
        assertThat(completed.examProjection().paceStatus()).isEqualTo("COMPLETED");
        assertThat(completed.examProjection().completionPercentage()).isEqualTo(100L);
        assertThat(completed.examProjection().estimatedDaysToFinish()).isEqualTo(0);
    }
}
