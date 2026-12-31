package com.aprovaflow.plan;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudyPlanMergeService {

    private static final String PLAN_NOT_FOUND = "Edital não encontrado.";

    private final StudyPlanRepository studyPlanRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final Clock clock;

    public StudyPlanMergeService(
            StudyPlanRepository studyPlanRepository,
            SubjectRepository subjectRepository,
            TopicRepository topicRepository,
            PlanLimitsPolicy planLimitsPolicy,
            Clock clock) {
        this.studyPlanRepository = studyPlanRepository;
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.planLimitsPolicy = planLimitsPolicy;
        this.clock = clock;
    }

    @Transactional
    public MergeStudyPlansResponse merge(UUID currentUserId, MergeStudyPlansRequest request) {
        List<UUID> sourceIds = validateSourcePlanIds(request.sourcePlanIds());
        List<StudyPlan> sourcePlans = new ArrayList<>(sourceIds.size());
        for (UUID planId : sourceIds) {
            StudyPlan owned = UserOwnedResources.requireOwned(
                    studyPlanRepository.findByIdAndUserId(planId, currentUserId),
                    PLAN_NOT_FOUND);
            sourcePlans.add(owned);
        }
        planLimitsPolicy.requirePlanCreationAllowed(
                currentUserId,
                studyPlanRepository.countByUserId(currentUserId));

        Map<String, SubjectAccumulator> unifiedSubjects = new LinkedHashMap<>();
        int totalInputSubjects = 0;
        int totalInputTopics = 0;

        for (StudyPlan sourcePlan : sourcePlans) {
            List<Subject> planSubjects = subjectRepository
                    .findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(
                            sourcePlan.getId(), currentUserId);
            totalInputSubjects += planSubjects.size();

            for (Subject sourceSubject : planSubjects) {
                String subjectKey = PlanTextNormalizer.comparisonKey(sourceSubject.getName());
                SubjectAccumulator subjectBucket = unifiedSubjects.computeIfAbsent(
                        subjectKey,
                        ignored -> new SubjectAccumulator(
                                sourceSubject.getName(),
                                sourceSubject.getColorHex(),
                                sourceSubject.getWeight()));
                subjectBucket.mergeAttributes(sourceSubject.getWeight());

                List<Topic> subjectTopics = topicRepository
                        .findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(
                                sourceSubject.getId(), currentUserId);
                totalInputTopics += subjectTopics.size();

                for (Topic sourceTopic : subjectTopics) {
                    String topicKey = PlanTextNormalizer.comparisonKey(sourceTopic.getName());
                    TopicAccumulator topicBucket = subjectBucket.topics.computeIfAbsent(
                            topicKey,
                            ignored -> new TopicAccumulator(
                                    sourceTopic.getName(),
                                    sourceTopic.getExternalQuestionsUrl(),
                                    sourceTopic.isCompleted()));
                    topicBucket.mergeAttributes(
                            sourceTopic.getExternalQuestionsUrl(),
                            sourceTopic.isCompleted());
                }
            }
        }

        Instant now = clock.instant();
        boolean shouldActivate = StudyPlanBatchWriter.resolveActivation(
                studyPlanRepository,
                currentUserId,
                request.activate(),
                now);

        List<StudyPlanBatchWriter.SubjectDraft> subjectDrafts = unifiedSubjects.values().stream()
                .map(bucket -> new StudyPlanBatchWriter.SubjectDraft(
                        bucket.name,
                        bucket.colorHex,
                        bucket.weight,
                        bucket.topics.values().stream()
                                .map(topic -> new StudyPlanBatchWriter.TopicDraft(
                                        topic.name,
                                        topic.externalQuestionsUrl,
                                        topic.completed))
                                .toList()))
                .toList();

        StudyPlanBatchWriter.BatchWriteResult result = StudyPlanBatchWriter.savePlanWithSubjectsAndTopics(
                studyPlanRepository,
                subjectRepository,
                topicRepository,
                currentUserId,
                request.name(),
                request.description(),
                request.examDate(),
                shouldActivate,
                subjectDrafts,
                now);

        return new MergeStudyPlansResponse(
                StudyPlanResponse.from(result.plan()),
                sourcePlans.size(),
                result.subjectsCount(),
                result.topicsCount(),
                totalInputSubjects - result.subjectsCount(),
                totalInputTopics - result.topicsCount());
    }

    private static List<UUID> validateSourcePlanIds(List<UUID> rawIds) {
        if (rawIds == null || rawIds.size() < 2) {
            throw new BusinessRuleException("Selecione ao menos 2 editais para mesclar.");
        }
        Set<UUID> seen = new HashSet<>(rawIds.size());
        for (UUID id : rawIds) {
            if (id == null) {
                throw new BusinessRuleException("O identificador do edital não pode ser nulo.");
            }
            if (!seen.add(id)) {
                throw new BusinessRuleException("A lista de editais para mesclar não pode conter duplicatas.");
            }
        }
        return rawIds;
    }

    private static final class SubjectAccumulator {
        private final String name;
        private final String colorHex;
        private int weight;
        private final Map<String, TopicAccumulator> topics = new LinkedHashMap<>();

        private SubjectAccumulator(String name, String colorHex, int weight) {
            this.name = name;
            this.colorHex = colorHex;
            this.weight = weight;
        }

        private void mergeAttributes(int candidateWeight) {
            if (candidateWeight > this.weight) {
                this.weight = candidateWeight;
            }
        }
    }

    private static final class TopicAccumulator {
        private final String name;
        private String externalQuestionsUrl;
        private boolean completed;

        private TopicAccumulator(String name, String externalQuestionsUrl, boolean completed) {
            this.name = name;
            this.externalQuestionsUrl = externalQuestionsUrl;
            this.completed = completed;
        }

        private void mergeAttributes(String candidateUrl, boolean candidateCompleted) {
            if (this.externalQuestionsUrl == null && candidateUrl != null) {
                this.externalQuestionsUrl = candidateUrl;
            }
            if (candidateCompleted) {
                this.completed = true;
            }
        }
    }
}
