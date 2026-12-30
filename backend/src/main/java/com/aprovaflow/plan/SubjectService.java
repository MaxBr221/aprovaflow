package com.aprovaflow.plan;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SubjectService {

    private static final String PLAN_NOT_FOUND = "Edital não encontrado.";
    private static final String SUBJECT_NOT_FOUND = "Matéria não encontrada.";

    private final StudyPlanRepository studyPlanRepository;
    private final SubjectRepository subjectRepository;
    private final Clock clock;

    public SubjectService(
            StudyPlanRepository studyPlanRepository,
            SubjectRepository subjectRepository,
            Clock clock) {
        this.studyPlanRepository = studyPlanRepository;
        this.subjectRepository = subjectRepository;
        this.clock = clock;
    }

    @Transactional
    public SubjectResponse create(UUID currentUserId, UUID planId, SaveSubjectRequest request) {
        requireOwnedPlan(currentUserId, planId);
        List<Subject> existing = subjectRepository
                .findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(planId, currentUserId);
        int nextCycleOrder = existing.isEmpty() ? 0 : existing.getLast().getCycleOrder() + 1;

        Subject created = Subject.create(
                planId,
                currentUserId,
                request.name(),
                request.colorHex(),
                request.weight(),
                nextCycleOrder,
                clock.instant());
        return SubjectResponse.from(subjectRepository.saveAndFlush(created));
    }

    @Transactional(readOnly = true)
    public List<SubjectResponse> list(UUID currentUserId, UUID planId) {
        requireOwnedPlan(currentUserId, planId);
        return subjectRepository
                .findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(planId, currentUserId)
                .stream()
                .map(SubjectResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public SubjectResponse getById(UUID currentUserId, UUID planId, UUID subjectId) {
        requireOwnedPlan(currentUserId, planId);
        Subject subject = findOwnedSubject(currentUserId, planId, subjectId);
        return SubjectResponse.from(subject);
    }

    @Transactional
    public SubjectResponse update(
            UUID currentUserId, UUID planId, UUID subjectId, SaveSubjectRequest request) {
        requireOwnedPlan(currentUserId, planId);
        Subject subject = findOwnedSubject(currentUserId, planId, subjectId);
        subject.updateDetails(request.name(), request.colorHex(), request.weight(), clock.instant());
        return SubjectResponse.from(subjectRepository.saveAndFlush(subject));
    }

    @Transactional
    public void delete(UUID currentUserId, UUID planId, UUID subjectId) {
        requireOwnedPlan(currentUserId, planId);
        Subject target = findOwnedSubject(currentUserId, planId, subjectId);
        subjectRepository.delete(target);
        subjectRepository.flush();

        List<Subject> remaining = subjectRepository
                .findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(planId, currentUserId);
        Instant now = clock.instant();
        List<Subject> shifted = new ArrayList<>();
        for (int i = 0; i < remaining.size(); i++) {
            Subject subject = remaining.get(i);
            if (subject.getCycleOrder() != i) {
                subject.updateCycleOrder(i, now);
                shifted.add(subject);
            }
        }
        if (!shifted.isEmpty()) {
            subjectRepository.saveAllAndFlush(shifted);
        }
    }

    @Transactional
    public List<SubjectResponse> reorder(
            UUID currentUserId, UUID planId, ReorderSubjectsRequest request) {
        requireOwnedPlan(currentUserId, planId);
        if (request == null || request.subjectIds() == null) {
            throw new BusinessRuleException("A lista de matérias para reordenação é obrigatória.");
        }

        List<UUID> requestedIds = request.subjectIds();
        if (requestedIds.stream().anyMatch(Objects::isNull)) {
            throw new BusinessRuleException("O identificador da matéria não pode ser nulo.");
        }

        Set<UUID> uniqueRequestedIds = new LinkedHashSet<>(requestedIds);
        if (uniqueRequestedIds.size() != requestedIds.size()) {
            throw new BusinessRuleException("A lista de reordenação não pode conter matérias duplicadas.");
        }

        List<Subject> currentSubjects = subjectRepository
                .findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(planId, currentUserId);
        Map<UUID, Subject> currentById = new LinkedHashMap<>();
        for (Subject subject : currentSubjects) {
            currentById.put(subject.getId(), subject);
        }

        if (uniqueRequestedIds.size() != currentById.size()
                || !currentById.keySet().equals(uniqueRequestedIds)) {
            throw new BusinessRuleException(
                    "A reordenação deve conter exatamente todas as matérias do edital.");
        }

        Instant now = clock.instant();
        List<Subject> reordered = new ArrayList<>(requestedIds.size());
        List<Subject> changed = new ArrayList<>();
        for (int i = 0; i < requestedIds.size(); i++) {
            Subject subject = currentById.get(requestedIds.get(i));
            if (subject.getCycleOrder() != i) {
                subject.updateCycleOrder(i, now);
                changed.add(subject);
            }
            reordered.add(subject);
        }
        if (!changed.isEmpty()) {
            subjectRepository.saveAllAndFlush(changed);
        }

        return reordered.stream().map(SubjectResponse::from).toList();
    }

    private StudyPlan requireOwnedPlan(UUID currentUserId, UUID planId) {
        return UserOwnedResources.requireOwned(
                studyPlanRepository.findByIdAndUserId(planId, currentUserId),
                PLAN_NOT_FOUND);
    }

    private Subject findOwnedSubject(UUID currentUserId, UUID planId, UUID subjectId) {
        return UserOwnedResources.requireOwned(
                subjectRepository.findByIdAndPlanIdAndUserId(subjectId, planId, currentUserId),
                SUBJECT_NOT_FOUND);
    }
}
