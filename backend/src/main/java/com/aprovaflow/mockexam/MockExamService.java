package com.aprovaflow.mockexam;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.plan.StudyPlan;
import com.aprovaflow.plan.StudyPlanRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MockExamService {

    private static final String PLAN_NOT_FOUND = "Edital não encontrado.";
    private static final String MOCK_EXAM_NOT_FOUND = "Simulado não encontrado.";

    private final MockExamRepository mockExamRepository;
    private final StudyPlanRepository studyPlanRepository;
    private final Clock clock;

    public MockExamService(
            MockExamRepository mockExamRepository,
            StudyPlanRepository studyPlanRepository,
            Clock clock) {
        this.mockExamRepository = mockExamRepository;
        this.studyPlanRepository = studyPlanRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MockExamOverviewResponse listOverview(UUID currentUserId, UUID requestedPlanId) {
        Optional<StudyPlan> targetPlan = resolveTargetPlan(currentUserId, requestedPlanId);
        if (targetPlan.isEmpty()) {
            return new MockExamOverviewResponse(
                    null, null, null, null, 0, null, null, null, null, List.of());
        }

        StudyPlan plan = targetPlan.get();
        List<MockExamResponse> items = mockExamRepository
                .findAllByUserIdAndPlanIdOrderByTakenOnAscCreatedAtAscIdAsc(
                        currentUserId, plan.getId())
                .stream()
                .map(MockExamResponse::from)
                .toList();

        Long daysUntilExam = resolveDaysUntilExam(plan.getExamDate());
        if (items.isEmpty()) {
            return new MockExamOverviewResponse(
                    plan.getId(),
                    plan.getName(),
                    plan.getExamDate(),
                    daysUntilExam,
                    0,
                    null,
                    null,
                    null,
                    null,
                    List.of());
        }

        BigDecimal latestNetScore = items.getLast().netScore();
        BigDecimal bestNetScore = items.stream()
                .map(MockExamResponse::netScore)
                .max(Comparator.naturalOrder())
                .orElse(null);
        BigDecimal sumPercentages = items.stream()
                .map(MockExamResponse::netPercentage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal averageNetPercentage = sumPercentages.divide(
                BigDecimal.valueOf(items.size()), 2, RoundingMode.HALF_UP);
        BigDecimal scoreDeltaSinceFirst = items.size() >= 2
                ? latestNetScore.subtract(items.getFirst().netScore()).setScale(2, RoundingMode.HALF_UP)
                : null;

        return new MockExamOverviewResponse(
                plan.getId(),
                plan.getName(),
                plan.getExamDate(),
                daysUntilExam,
                items.size(),
                latestNetScore,
                bestNetScore,
                averageNetPercentage,
                scoreDeltaSinceFirst,
                items);
    }

    @Transactional
    public MockExamResponse create(UUID currentUserId, SaveMockExamRequest request) {
        MockExam.Spec spec = validateAndResolvePlanSpec(currentUserId, request);
        MockExam exam = MockExam.record(currentUserId, spec, clock.instant());
        return MockExamResponse.from(mockExamRepository.saveAndFlush(exam));
    }

    @Transactional
    public MockExamResponse update(
            UUID currentUserId, UUID mockExamId, SaveMockExamRequest request) {
        MockExam existing = UserOwnedResources.requireOwned(
                mockExamRepository.findByIdAndUserId(mockExamId, currentUserId),
                MOCK_EXAM_NOT_FOUND);
        MockExam.Spec spec = validateAndResolvePlanSpec(currentUserId, request);
        existing.updateDetails(spec, clock.instant());
        return MockExamResponse.from(mockExamRepository.saveAndFlush(existing));
    }

    @Transactional
    public void delete(UUID currentUserId, UUID mockExamId) {
        MockExam existing = UserOwnedResources.requireOwned(
                mockExamRepository.findByIdAndUserId(mockExamId, currentUserId),
                MOCK_EXAM_NOT_FOUND);
        mockExamRepository.delete(existing);
    }

    private MockExam.Spec validateAndResolvePlanSpec(
            UUID currentUserId, SaveMockExamRequest request) {
        if (request == null) {
            throw new BusinessRuleException("Os dados do simulado são obrigatórios.");
        }
        UserOwnedResources.requireOwned(
                studyPlanRepository.findByIdAndUserId(request.planId(), currentUserId),
                PLAN_NOT_FOUND);
        return request.toSpec();
    }

    private Optional<StudyPlan> resolveTargetPlan(UUID currentUserId, UUID requestedPlanId) {
        if (requestedPlanId != null) {
            return Optional.of(UserOwnedResources.requireOwned(
                    studyPlanRepository.findByIdAndUserId(requestedPlanId, currentUserId),
                    PLAN_NOT_FOUND));
        }
        return studyPlanRepository.findByUserIdAndActiveTrue(currentUserId)
                .or(() -> studyPlanRepository
                        .findAllByUserIdOrderByActiveDescCreatedAtDescIdDesc(currentUserId)
                        .stream()
                        .findFirst());
    }

    private Long resolveDaysUntilExam(LocalDate examDate) {
        if (examDate == null) {
            return null;
        }
        LocalDate todayUtc = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        return ChronoUnit.DAYS.between(todayUtc, examDate);
    }
}
