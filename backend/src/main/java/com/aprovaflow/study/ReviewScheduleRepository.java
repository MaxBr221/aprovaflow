package com.aprovaflow.study;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ReviewScheduleRepository extends JpaRepository<ReviewSchedule, UUID> {

    Optional<ReviewSchedule> findByIdAndUserId(UUID id, UUID userId);

    Optional<ReviewSchedule> findByTopicIdAndUserId(UUID topicId, UUID userId);

    void deleteByTopicIdAndUserId(UUID topicId, UUID userId);

    List<ReviewSchedule> findAllByUserIdOrderByNextReviewDateAscIdAsc(UUID userId);

    long countByUserIdAndNextReviewDateLessThanEqual(UUID userId, LocalDate todayUtc);

    @Query("""
            SELECT new com.aprovaflow.study.ReviewTopicRow(
                r.id,
                r.topicId,
                t.name,
                t.externalQuestionsUrl,
                s.id,
                s.name,
                s.colorHex,
                p.id,
                p.name,
                r.accuracyRate,
                r.status,
                r.lastStudiedAt,
                r.nextReviewDate,
                COALESCE(SUM(ss.questionsAttempted), 0L),
                COALESCE(SUM(ss.questionsCorrect), 0L)
            )
            FROM ReviewSchedule r
            JOIN Topic t ON t.id = r.topicId AND t.userId = r.userId
            JOIN Subject s ON s.id = t.subjectId AND s.userId = r.userId
            JOIN StudyPlan p ON p.id = s.planId AND p.userId = r.userId
            LEFT JOIN StudySession ss ON ss.topicId = r.topicId AND ss.userId = r.userId
            WHERE r.userId = :userId
            GROUP BY
                r.id,
                r.topicId,
                t.name,
                t.externalQuestionsUrl,
                s.id,
                s.name,
                s.colorHex,
                p.id,
                p.name,
                r.accuracyRate,
                r.status,
                r.lastStudiedAt,
                r.nextReviewDate
            ORDER BY r.nextReviewDate ASC, r.id ASC
            """)
    List<ReviewTopicRow> findReviewRowsByUserId(@Param("userId") UUID userId);

    default Optional<ReviewTopicRow> findReviewRowByUserIdAndTopicId(UUID userId, UUID topicId) {
        if (topicId == null) {
            return Optional.empty();
        }
        return findReviewRowsByUserId(userId).stream()
                .filter(row -> topicId.equals(row.topicId()))
                .findFirst();
    }
}
