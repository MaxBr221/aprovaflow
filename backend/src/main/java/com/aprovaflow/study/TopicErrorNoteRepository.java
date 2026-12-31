package com.aprovaflow.study;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TopicErrorNoteRepository extends JpaRepository<TopicErrorNote, UUID> {

    Optional<TopicErrorNote> findByIdAndUserId(UUID id, UUID userId);

    long countByUserId(UUID userId);

    List<TopicErrorNote> findAllByUserIdAndTopicIdOrderByResolvedAscCreatedAtDescIdDesc(
            UUID userId, UUID topicId);

    @Query("""
            SELECT new com.aprovaflow.study.TopicErrorNoteRow(
                n.id,
                n.topicId,
                t.name,
                s.id,
                s.name,
                s.colorHex,
                n.summary,
                n.details,
                n.questionUrl,
                n.resolved,
                n.resolvedAt,
                n.createdAt,
                n.updatedAt,
                n.cardType,
                n.answer,
                n.easeFactor,
                n.intervalDays,
                n.repetitions,
                n.lapses,
                n.nextReviewDate,
                n.lastReviewedAt
            )
            FROM TopicErrorNote n
            JOIN Topic t ON t.id = n.topicId AND t.userId = n.userId
            JOIN Subject s ON s.id = t.subjectId AND s.userId = n.userId
            WHERE n.userId = :userId
              AND (:topicId IS NULL OR n.topicId = :topicId)
            ORDER BY n.resolved ASC, n.nextReviewDate ASC, n.createdAt DESC, n.id DESC
            """)
    List<TopicErrorNoteRow> findRowsByUserId(
            @Param("userId") UUID userId, @Param("topicId") UUID topicId);
}
