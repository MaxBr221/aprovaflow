package com.aprovaflow.plan;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

final class StudyPlanBatchWriter {

    private StudyPlanBatchWriter() {}

    record TopicDraft(String name, String externalQuestionsUrl, boolean completed) {
        TopicDraft(String name) {
            this(name, null, false);
        }
    }

    record SubjectDraft(String name, String colorHex, int weight, List<TopicDraft> topics) {}

    record BatchWriteResult(StudyPlan plan, int subjectsCount, int topicsCount) {}

    static boolean resolveActivation(
            StudyPlanRepository studyPlanRepository,
            UUID currentUserId,
            boolean requestedActivate,
            Instant now) {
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

    static BatchWriteResult savePlanWithSubjectsAndTopics(
            StudyPlanRepository studyPlanRepository,
            SubjectRepository subjectRepository,
            TopicRepository topicRepository,
            UUID currentUserId,
            String name,
            String description,
            LocalDate examDate,
            boolean shouldActivate,
            List<SubjectDraft> subjects,
            Instant now) {
        StudyPlan savedPlan = studyPlanRepository.saveAndFlush(StudyPlan.create(
                currentUserId,
                name,
                description,
                examDate,
                shouldActivate,
                now));

        List<Subject> subjectsToSave = new ArrayList<>(subjects.size());
        for (int i = 0; i < subjects.size(); i++) {
            SubjectDraft draft = subjects.get(i);
            subjectsToSave.add(Subject.create(
                    savedPlan.getId(),
                    currentUserId,
                    draft.name(),
                    draft.colorHex(),
                    draft.weight(),
                    i,
                    now));
        }
        List<Subject> savedSubjects = subjectRepository.saveAllAndFlush(subjectsToSave);

        List<Topic> topicsToSave = new ArrayList<>();
        for (int i = 0; i < savedSubjects.size(); i++) {
            Subject savedSubject = savedSubjects.get(i);
            List<TopicDraft> topicDrafts = subjects.get(i).topics();
            for (int j = 0; j < topicDrafts.size(); j++) {
                TopicDraft topicDraft = topicDrafts.get(j);
                Topic created = Topic.create(
                        savedSubject.getId(),
                        currentUserId,
                        topicDraft.name(),
                        topicDraft.externalQuestionsUrl(),
                        j,
                        now);
                if (topicDraft.completed()) {
                    created.toggleCompleted(now);
                }
                topicsToSave.add(created);
            }
        }
        if (!topicsToSave.isEmpty()) {
            topicRepository.saveAllAndFlush(topicsToSave);
        }

        return new BatchWriteResult(savedPlan, savedSubjects.size(), topicsToSave.size());
    }
}
