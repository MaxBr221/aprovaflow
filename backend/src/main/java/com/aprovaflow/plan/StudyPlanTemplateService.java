package com.aprovaflow.plan;

import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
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

        StudyPlan savedPlan = studyPlanRepository.saveAndFlush(StudyPlan.create(
                currentUserId,
                template.planName(),
                template.planDescription(),
                null,
                shouldActivate,
                now));

        List<Subject> subjectsToSave = new ArrayList<>(template.subjects().size());
        for (int i = 0; i < template.subjects().size(); i++) {
            StudyPlanTemplateCatalog.SubjectSeed seed = template.subjects().get(i);
            subjectsToSave.add(Subject.create(
                    savedPlan.getId(),
                    currentUserId,
                    seed.name(),
                    seed.colorHex(),
                    seed.weight(),
                    i,
                    now));
        }
        List<Subject> savedSubjects = subjectRepository.saveAllAndFlush(subjectsToSave);

        List<Topic> topicsToSave = new ArrayList<>();
        for (int i = 0; i < savedSubjects.size(); i++) {
            Subject savedSubject = savedSubjects.get(i);
            List<String> topicNames = template.subjects().get(i).topics();
            for (int j = 0; j < topicNames.size(); j++) {
                topicsToSave.add(Topic.create(
                        savedSubject.getId(),
                        currentUserId,
                        topicNames.get(j),
                        null,
                        j,
                        now));
            }
        }
        topicRepository.saveAllAndFlush(topicsToSave);

        return StudyPlanResponse.from(savedPlan);
    }
}
