package com.aprovaflow.plan;

import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudyPlanTemplateService {

    private final StudyPlanRepository studyPlanRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final Clock clock;

    public StudyPlanTemplateService(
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
    public StudyPlanResponse createFromTemplate(UUID currentUserId, String rawType) {
        StudyPlanTemplateType type = StudyPlanTemplateType.fromPath(rawType);
        planLimitsPolicy.requirePlanCreationAllowed(
                currentUserId,
                studyPlanRepository.countByUserId(currentUserId));
        StudyPlanTemplateCatalog.TemplateDefinition template =
                StudyPlanTemplateCatalog.definitionFor(type);

        Instant now = clock.instant();
        boolean shouldActivate = !studyPlanRepository.existsByUserIdAndActiveTrue(currentUserId);

        List<StudyPlanBatchWriter.SubjectDraft> subjectDrafts = template.subjects().stream()
                .map(seed -> new StudyPlanBatchWriter.SubjectDraft(
                        seed.name(),
                        seed.colorHex(),
                        seed.weight(),
                        seed.topics().stream()
                                .map(StudyPlanBatchWriter.TopicDraft::new)
                                .toList()))
                .toList();

        StudyPlanBatchWriter.BatchWriteResult result = StudyPlanBatchWriter.savePlanWithSubjectsAndTopics(
                studyPlanRepository,
                subjectRepository,
                topicRepository,
                currentUserId,
                template.planName(),
                template.planDescription(),
                null,
                shouldActivate,
                subjectDrafts,
                now);

        return StudyPlanResponse.from(result.plan());
    }
}
