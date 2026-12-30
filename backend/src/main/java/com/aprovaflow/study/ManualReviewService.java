package com.aprovaflow.study;

import com.aprovaflow.auth.UserOwnedResources;
import com.aprovaflow.common.exception.BusinessRuleException;
import com.aprovaflow.plan.TopicRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManualReviewService {

    private static final String TOPIC_NOT_FOUND = "Tópico não encontrado.";

    private final TopicRepository topicRepository;
    private final ReviewScheduleRepository reviewScheduleRepository;
    private final Clock clock;

    public ManualReviewService(
            TopicRepository topicRepository,
            ReviewScheduleRepository reviewScheduleRepository,
            Clock clock) {
        this.topicRepository = topicRepository;
        this.reviewScheduleRepository = reviewScheduleRepository;
        this.clock = clock;
    }

    @Transactional
    public ReviewScheduleSummary schedule(UUID currentUserId, ScheduleManualReviewRequest request) {
        if (request == null || request.topicId() == null || request.nextReviewDate() == null) {
            throw new BusinessRuleException("O tópico e a data da próxima revisão são obrigatórios.");
        }

        Instant now = clock.instant();
        LocalDate todayUtc = LocalDate.ofInstant(now, ZoneOffset.UTC);
        if (request.nextReviewDate().isBefore(todayUtc)) {
            throw new BusinessRuleException("A data da próxima revisão não pode ser anterior a hoje.");
        }

        UserOwnedResources.requireOwned(
                topicRepository.findByIdAndUserId(request.topicId(), currentUserId),
                TOPIC_NOT_FOUND);

        ReviewSchedule schedule = reviewScheduleRepository
                .findByTopicIdAndUserId(request.topicId(), currentUserId)
                .map(existing -> {
                    ReviewStatus nextStatus =
                            request.status() != null ? request.status() : existing.getStatus();
                    existing.reschedule(
                            existing.getAccuracyRate(),
                            nextStatus,
                            existing.getLastStudiedAt(),
                            request.nextReviewDate(),
                            now);
                    return existing;
                })
                .orElseGet(() -> ReviewSchedule.create(
                        request.topicId(),
                        currentUserId,
                        null,
                        request.status() != null ? request.status() : ReviewStatus.ATTENTION,
                        now,
                        request.nextReviewDate(),
                        now));

        ReviewSchedule saved = reviewScheduleRepository.saveAndFlush(schedule);
        return ReviewScheduleSummary.from(saved);
    }
}
