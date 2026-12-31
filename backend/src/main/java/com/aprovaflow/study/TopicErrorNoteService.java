package com.aprovaflow.study;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.plan.TopicRepository;
import com.aprovaflow.user.PlanLimitsPolicy;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TopicErrorNoteService {

    private static final String TOPIC_NOT_FOUND = "Tópico não encontrado.";
    private static final String NOTE_NOT_FOUND = "Anotação do caderno de erros não encontrada.";

    private final TopicErrorNoteRepository errorNoteRepository;
    private final TopicRepository topicRepository;
    private final PlanLimitsPolicy planLimitsPolicy;
    private final Clock clock;

    public TopicErrorNoteService(
            TopicErrorNoteRepository errorNoteRepository,
            TopicRepository topicRepository,
            PlanLimitsPolicy planLimitsPolicy,
            Clock clock) {
        this.errorNoteRepository = errorNoteRepository;
        this.topicRepository = topicRepository;
        this.planLimitsPolicy = planLimitsPolicy;
        this.clock = clock;
    }

    @Transactional
    public TopicErrorNoteResponse create(
            UUID currentUserId,
            UUID topicId,
            SaveTopicErrorNoteRequest request) {
        if (request == null) {
            throw new BusinessRuleException("Os dados da anotação são obrigatórios.");
        }
        UserOwnedResources.requireOwned(
                topicRepository.findByIdAndUserId(topicId, currentUserId),
                TOPIC_NOT_FOUND);

        long currentCount = errorNoteRepository.countByUserId(currentUserId);
        planLimitsPolicy.requireErrorNoteCreationAllowed(currentUserId, currentCount);

        FlashcardType targetType =
                request.cardType() == null ? FlashcardType.BASIC : request.cardType();
        planLimitsPolicy.requireErrorNoteCardTypeAllowed(currentUserId, targetType);

        Instant now = clock.instant();
        TopicErrorNote note = TopicErrorNote.create(
                topicId,
                currentUserId,
                request.summary(),
                request.details(),
                request.questionUrl(),
                targetType,
                request.answer(),
                now);
        TopicErrorNote saved = errorNoteRepository.saveAndFlush(note);
        return TopicErrorNoteResponse.from(saved, todayUtc(now));
    }

    @Transactional(readOnly = true)
    public List<TopicErrorNoteResponse> listByTopic(UUID currentUserId, UUID topicId) {
        UserOwnedResources.requireOwned(
                topicRepository.findByIdAndUserId(topicId, currentUserId),
                TOPIC_NOT_FOUND);
        LocalDate today = todayUtc(clock.instant());
        return errorNoteRepository
                .findAllByUserIdAndTopicIdOrderByResolvedAscCreatedAtDescIdDesc(currentUserId, topicId)
                .stream()
                .map(note -> TopicErrorNoteResponse.from(note, today))
                .toList();
    }

    @Transactional(readOnly = true)
    public TopicErrorNotesOverviewResponse listOverview(
            UUID currentUserId,
            UUID topicIdFilter,
            Boolean resolvedFilter) {
        return listOverview(currentUserId, topicIdFilter, resolvedFilter, null);
    }

    @Transactional(readOnly = true)
    public TopicErrorNotesOverviewResponse listOverview(
            UUID currentUserId,
            UUID topicIdFilter,
            Boolean resolvedFilter,
            Boolean dueOnly) {
        LocalDate today = todayUtc(clock.instant());
        List<TopicErrorNoteRow> scopedRows = errorNoteRepository.findRowsByUserId(currentUserId, topicIdFilter);
        long totalCount = errorNoteRepository.countByUserId(currentUserId);
        long pendingCount = scopedRows.stream().filter(row -> !row.resolved()).count();
        long dueCount = scopedRows.stream().filter(row -> row.isDueOn(today)).count();

        List<TopicErrorNoteResponse> items = scopedRows.stream()
                .filter(row -> resolvedFilter == null || row.resolved() == resolvedFilter)
                .filter(row -> !Boolean.TRUE.equals(dueOnly) || row.isDueOn(today))
                .map(row -> TopicErrorNoteResponse.fromRow(row, today))
                .toList();

        Integer maxNotes = planLimitsPolicy.maxErrorNotesFor(currentUserId);
        boolean canCreateMore = maxNotes == null || totalCount < maxNotes;

        return new TopicErrorNotesOverviewResponse(
                items,
                totalCount,
                pendingCount,
                maxNotes,
                canCreateMore,
                dueCount);
    }

    @Transactional
    public TopicErrorNoteResponse update(
            UUID currentUserId,
            UUID noteId,
            SaveTopicErrorNoteRequest request) {
        if (request == null) {
            throw new BusinessRuleException("Os dados da anotação são obrigatórios.");
        }
        TopicErrorNote note = UserOwnedResources.requireOwned(
                errorNoteRepository.findByIdAndUserId(noteId, currentUserId),
                NOTE_NOT_FOUND);
        FlashcardType targetType =
                request.cardType() == null ? note.getCardType() : request.cardType();
        planLimitsPolicy.requireErrorNoteCardTypeAllowed(currentUserId, targetType);

        Instant now = clock.instant();
        note.update(
                request.summary(),
                request.details(),
                request.questionUrl(),
                targetType,
                request.answer(),
                now);
        return TopicErrorNoteResponse.from(errorNoteRepository.saveAndFlush(note), todayUtc(now));
    }

    @Transactional
    public TopicErrorNoteResponse reviewFlashcard(
            UUID currentUserId,
            UUID noteId,
            ReviewFlashcardRequest request) {
        if (request == null || request.rating() == null) {
            throw new BusinessRuleException("A avaliação do flashcard é obrigatória.");
        }
        TopicErrorNote note = UserOwnedResources.requireOwned(
                errorNoteRepository.findByIdAndUserId(noteId, currentUserId),
                NOTE_NOT_FOUND);
        Instant now = clock.instant();
        note.applySm2Review(request.rating(), now);
        return TopicErrorNoteResponse.from(errorNoteRepository.saveAndFlush(note), todayUtc(now));
    }

    @Transactional
    public TopicErrorNoteResponse toggleResolved(UUID currentUserId, UUID noteId) {
        TopicErrorNote note = UserOwnedResources.requireOwned(
                errorNoteRepository.findByIdAndUserId(noteId, currentUserId),
                NOTE_NOT_FOUND);
        Instant now = clock.instant();
        note.toggleResolved(now);
        return TopicErrorNoteResponse.from(errorNoteRepository.saveAndFlush(note), todayUtc(now));
    }

    @Transactional
    public void delete(UUID currentUserId, UUID noteId) {
        TopicErrorNote note = UserOwnedResources.requireOwned(
                errorNoteRepository.findByIdAndUserId(noteId, currentUserId),
                NOTE_NOT_FOUND);
        errorNoteRepository.delete(note);
        errorNoteRepository.flush();
    }

    private static LocalDate todayUtc(Instant instant) {
        return LocalDate.ofInstant(instant, ZoneOffset.UTC);
    }
}
