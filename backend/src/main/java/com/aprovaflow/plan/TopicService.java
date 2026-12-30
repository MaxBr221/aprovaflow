package com.aprovaflow.plan;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TopicService {

    private static final String SUBJECT_NOT_FOUND = "Matéria não encontrada.";
    private static final String TOPIC_NOT_FOUND = "Tópico não encontrado.";
    private static final Pattern LINE_BREAKS = Pattern.compile("\\r\\n|\\r|\\n");

    private final SubjectRepository subjectRepository;
    private final TopicRepository topicRepository;
    private final Clock clock;

    public TopicService(
            SubjectRepository subjectRepository,
            TopicRepository topicRepository,
            Clock clock) {
        this.subjectRepository = subjectRepository;
        this.topicRepository = topicRepository;
        this.clock = clock;
    }

    @Transactional
    public TopicResponse create(UUID currentUserId, UUID subjectId, SaveTopicRequest request) {
        requireOwnedSubject(currentUserId, subjectId);
        int nextSortOrder = nextSortOrder(currentUserId, subjectId);

        Topic created = Topic.create(
                subjectId,
                currentUserId,
                request.name(),
                request.externalQuestionsUrl(),
                nextSortOrder,
                clock.instant());
        return TopicResponse.from(topicRepository.saveAndFlush(created));
    }

    @Transactional
    public List<TopicResponse> createBulk(
            UUID currentUserId, UUID subjectId, BulkCreateTopicsRequest request) {
        requireOwnedSubject(currentUserId, subjectId);
        List<String> topicNames = parseTopicLines(request == null ? null : request.rawText());

        int baseSortOrder = nextSortOrder(currentUserId, subjectId);
        Instant now = clock.instant();
        List<Topic> toSave = new ArrayList<>(topicNames.size());
        for (int i = 0; i < topicNames.size(); i++) {
            toSave.add(Topic.create(
                    subjectId,
                    currentUserId,
                    topicNames.get(i),
                    null,
                    baseSortOrder + i,
                    now));
        }

        return topicRepository.saveAllAndFlush(toSave)
                .stream()
                .map(TopicResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TopicResponse> list(UUID currentUserId, UUID subjectId) {
        requireOwnedSubject(currentUserId, subjectId);
        return topicRepository
                .findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(subjectId, currentUserId)
                .stream()
                .map(TopicResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public TopicResponse getById(UUID currentUserId, UUID subjectId, UUID topicId) {
        requireOwnedSubject(currentUserId, subjectId);
        Topic topic = findOwnedTopic(currentUserId, subjectId, topicId);
        return TopicResponse.from(topic);
    }

    @Transactional
    public TopicResponse update(
            UUID currentUserId, UUID subjectId, UUID topicId, SaveTopicRequest request) {
        requireOwnedSubject(currentUserId, subjectId);
        Topic topic = findOwnedTopic(currentUserId, subjectId, topicId);
        topic.updateDetails(request.name(), request.externalQuestionsUrl(), clock.instant());
        return TopicResponse.from(topicRepository.saveAndFlush(topic));
    }

    @Transactional
    public TopicResponse toggleComplete(UUID currentUserId, UUID subjectId, UUID topicId) {
        requireOwnedSubject(currentUserId, subjectId);
        Topic topic = findOwnedTopic(currentUserId, subjectId, topicId);
        topic.toggleCompleted(clock.instant());
        return TopicResponse.from(topicRepository.saveAndFlush(topic));
    }

    @Transactional
    public void delete(UUID currentUserId, UUID subjectId, UUID topicId) {
        requireOwnedSubject(currentUserId, subjectId);
        Topic target = findOwnedTopic(currentUserId, subjectId, topicId);
        topicRepository.delete(target);
        topicRepository.flush();

        List<Topic> remaining = topicRepository
                .findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(subjectId, currentUserId);
        Instant now = clock.instant();
        List<Topic> shifted = new ArrayList<>();
        for (int i = 0; i < remaining.size(); i++) {
            Topic topic = remaining.get(i);
            if (topic.getSortOrder() != i) {
                topic.updateSortOrder(i, now);
                shifted.add(topic);
            }
        }
        if (!shifted.isEmpty()) {
            topicRepository.saveAllAndFlush(shifted);
        }
    }

    private int nextSortOrder(UUID currentUserId, UUID subjectId) {
        List<Topic> existing = topicRepository
                .findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(subjectId, currentUserId);
        return existing.isEmpty() ? 0 : existing.getLast().getSortOrder() + 1;
    }

    private static List<String> parseTopicLines(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            throw new BusinessRuleException("Informe ao menos um tópico válido.");
        }
        String[] lines = LINE_BREAKS.split(rawText, -1);
        List<String> parsed = new ArrayList<>();
        for (String line : lines) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) {
                parsed.add(trimmed);
            }
        }
        if (parsed.isEmpty()) {
            throw new BusinessRuleException("Informe ao menos um tópico válido.");
        }
        return parsed;
    }

    private Subject requireOwnedSubject(UUID currentUserId, UUID subjectId) {
        return UserOwnedResources.requireOwned(
                subjectRepository.findByIdAndUserId(subjectId, currentUserId),
                SUBJECT_NOT_FOUND);
    }

    private Topic findOwnedTopic(UUID currentUserId, UUID subjectId, UUID topicId) {
        return UserOwnedResources.requireOwned(
                topicRepository.findByIdAndSubjectIdAndUserId(topicId, subjectId, currentUserId),
                TOPIC_NOT_FOUND);
    }
}
