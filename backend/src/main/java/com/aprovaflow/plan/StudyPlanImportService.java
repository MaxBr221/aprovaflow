package com.aprovaflow.plan;

import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudyPlanImportService {

    private final StudyPlanRepository studyPlanRepository;
    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final Clock clock;

    public StudyPlanImportService(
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
    public ImportedStudyPlanResponse importDraft(UUID currentUserId, ImportStudyPlanRequest request) {
        planLimitsPolicy.requirePlanCreationAllowed(
                currentUserId,
                studyPlanRepository.countByUserId(currentUserId));

        List<StudyPlanBatchWriter.SubjectDraft> subjectDrafts = toValidatedSubjectDrafts(request.subjects());

        Instant now = clock.instant();
        boolean shouldActivate = StudyPlanBatchWriter.resolveActivation(
                studyPlanRepository,
                currentUserId,
                request.activate(),
                now);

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

        return new ImportedStudyPlanResponse(
                StudyPlanResponse.from(result.plan()),
                result.subjectsCount(),
                result.topicsCount());
    }

    private static List<StudyPlanBatchWriter.SubjectDraft> toValidatedSubjectDrafts(
            List<ImportStudyPlanRequest.ImportSubjectItem> rawSubjects) {
        Set<String> seenSubjects = new HashSet<>(rawSubjects.size());
        List<StudyPlanBatchWriter.SubjectDraft> drafts = new ArrayList<>(rawSubjects.size());

        for (ImportStudyPlanRequest.ImportSubjectItem item : rawSubjects) {
            String subjectKey = PlanTextNormalizer.comparisonKey(item.name());
            if (!seenSubjects.add(subjectKey)) {
                throw new BusinessRuleException(
                        "Matéria duplicada na revisão do edital: '" + item.name().trim() + "'.");
            }

            Set<String> seenTopics = new HashSet<>(item.topics().size());
            List<StudyPlanBatchWriter.TopicDraft> topicDrafts = new ArrayList<>(item.topics().size());
            for (ImportStudyPlanRequest.ImportTopicItem topic : item.topics()) {
                String topicKey = PlanTextNormalizer.comparisonKey(topic.name());
                if (!seenTopics.add(topicKey)) {
                    throw new BusinessRuleException(
                            "Tópico duplicado na matéria '" + item.name().trim() + "': '" + topic.name().trim() + "'.");
                }
                topicDrafts.add(new StudyPlanBatchWriter.TopicDraft(
                        topic.name(),
                        topic.externalQuestionsUrl(),
                        false));
            }

            drafts.add(new StudyPlanBatchWriter.SubjectDraft(
                    item.name(),
                    item.colorHex(),
                    item.weight(),
                    topicDrafts));
        }

        return drafts;
    }
}
