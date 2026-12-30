package com.aprovaflow.plan;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudyPlanMergeService {

    private static final Pattern DIACRITICS_PATTERN = Pattern.compile("\\p{M}+");
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");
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
                String subjectKey = normalizeComparisonKey(sourceSubject.getName());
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
                    String topicKey = normalizeComparisonKey(sourceTopic.getName());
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
        boolean shouldActivate = resolveActivation(currentUserId, request.activate(), now);

        StudyPlan mergedPlan = studyPlanRepository.saveAndFlush(StudyPlan.create(
                currentUserId,
                request.name(),
                request.description(),
                request.examDate(),
                shouldActivate,
                now));

        List<Subject> subjectsToSave = new ArrayList<>(unifiedSubjects.size());
        List<SubjectAccumulator> orderedBuckets = new ArrayList<>(unifiedSubjects.values());
        for (int i = 0; i < orderedBuckets.size(); i++) {
            SubjectAccumulator bucket = orderedBuckets.get(i);
            subjectsToSave.add(Subject.create(
                    mergedPlan.getId(),
                    currentUserId,
                    bucket.name,
                    bucket.colorHex,
                    bucket.weight,
                    i,
                    now));
        }
        List<Subject> savedSubjects = subjectRepository.saveAllAndFlush(subjectsToSave);

        List<Topic> topicsToSave = new ArrayList<>();
        for (int i = 0; i < savedSubjects.size(); i++) {
            Subject savedSubject = savedSubjects.get(i);
            List<TopicAccumulator> topicBuckets = new ArrayList<>(orderedBuckets.get(i).topics.values());
            for (int j = 0; j < topicBuckets.size(); j++) {
                TopicAccumulator topicBucket = topicBuckets.get(j);
                Topic created = Topic.create(
                        savedSubject.getId(),
                        currentUserId,
                        topicBucket.name,
                        topicBucket.externalQuestionsUrl,
                        j,
                        now);
                if (topicBucket.completed) {
                    created.toggleCompleted(now);
                }
                topicsToSave.add(created);
            }
        }
        topicRepository.saveAllAndFlush(topicsToSave);

        return new MergeStudyPlansResponse(
                StudyPlanResponse.from(mergedPlan),
                sourcePlans.size(),
                savedSubjects.size(),
                topicsToSave.size(),
                totalInputSubjects - savedSubjects.size(),
                totalInputTopics - topicsToSave.size());
    }

    private boolean resolveActivation(UUID currentUserId, boolean requestedActivate, Instant now) {
        if (requestedActivate) {
            studyPlanRepository.findByUserIdAndActiveTrue(currentUserId)
                    .ifPresent(current -> {
                        current.deactivate(now);
                        studyPlanRepository.saveAndFlush(current);
                    });
            return true;
        }
        return !studyPlanRepository.existsByUserIdAndActiveTrue(currentUserId);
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

    static String normalizeComparisonKey(String rawName) {
        if (rawName == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(rawName.trim(), Normalizer.Form.NFD);
        String withoutDiacritics = DIACRITICS_PATTERN.matcher(decomposed).replaceAll("");
        String collapsed = WHITESPACE_PATTERN.matcher(withoutDiacritics).replaceAll(" ").trim();
        return collapsed.toLowerCase(Locale.ROOT);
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
