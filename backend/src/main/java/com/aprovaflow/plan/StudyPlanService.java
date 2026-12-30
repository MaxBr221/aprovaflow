package com.aprovaflow.plan;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudyPlanService {

    private static final String PLAN_NOT_FOUND = "Edital não encontrado.";

    private final StudyPlanRepository studyPlanRepository;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final Clock clock;

    public StudyPlanService(
            StudyPlanRepository studyPlanRepository,
            PlanLimitsPolicy planLimitsPolicy,
            Clock clock) {
        this.studyPlanRepository = studyPlanRepository;
        this.planLimitsPolicy = planLimitsPolicy;
        this.clock = clock;
    }

    @Transactional
    public StudyPlanResponse create(UUID currentUserId, SaveStudyPlanRequest request) {
        planLimitsPolicy.requirePlanCreationAllowed(
                currentUserId,
                studyPlanRepository.countByUserId(currentUserId));
        boolean shouldActivate = !studyPlanRepository.existsByUserIdAndActiveTrue(currentUserId);
        StudyPlan plan = StudyPlan.create(
                currentUserId,
                request.name(),
                request.description(),
                request.examDate(),
                shouldActivate,
                clock.instant());
        StudyPlan saved = studyPlanRepository.saveAndFlush(plan);
        return StudyPlanResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<StudyPlanResponse> list(UUID currentUserId) {
        return studyPlanRepository
                .findAllByUserIdOrderByActiveDescCreatedAtDescIdDesc(currentUserId)
                .stream()
                .map(StudyPlanResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public StudyPlanResponse getById(UUID currentUserId, UUID planId) {
        StudyPlan plan = findOwnedPlan(currentUserId, planId);
        return StudyPlanResponse.from(plan);
    }

    @Transactional
    public StudyPlanResponse update(UUID currentUserId, UUID planId, SaveStudyPlanRequest request) {
        StudyPlan plan = findOwnedPlan(currentUserId, planId);
        plan.updateDetails(request.name(), request.description(), request.examDate(), clock.instant());
        return StudyPlanResponse.from(plan);
    }

    @Transactional
    public StudyPlanResponse activate(UUID currentUserId, UUID planId) {
        StudyPlan target = findOwnedPlan(currentUserId, planId);
        Instant now = clock.instant();

        studyPlanRepository.findByUserIdAndActiveTrue(currentUserId)
                .filter(current -> !current.getId().equals(target.getId()))
                .ifPresent(current -> {
                    current.deactivate(now);
                    studyPlanRepository.saveAndFlush(current);
                });

        if (!target.isActive()) {
            target.activate(now);
            studyPlanRepository.saveAndFlush(target);
        }

        return StudyPlanResponse.from(target);
    }

    @Transactional
    public void delete(UUID currentUserId, UUID planId) {
        StudyPlan target = findOwnedPlan(currentUserId, planId);
        studyPlanRepository.delete(target);
    }

    private StudyPlan findOwnedPlan(UUID currentUserId, UUID planId) {
        return UserOwnedResources.requireOwned(
                studyPlanRepository.findByIdAndUserId(planId, currentUserId),
                PLAN_NOT_FOUND);
    }
}
