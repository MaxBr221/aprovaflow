package com.aprovaflow.study;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StudySessionRepository extends JpaRepository<StudySession, UUID> {

    Optional<StudySession> findByIdAndUserId(UUID id, UUID userId);

    List<StudySession> findAllByUserIdOrderByFinishedAtDescIdDesc(UUID userId);

    List<StudySession> findAllByUserIdAndFinishedAtGreaterThanEqualOrderByFinishedAtDescIdDesc(
            UUID userId, Instant fromInclusive);

    List<StudySession> findAllByTopicIdAndUserIdOrderByFinishedAtAscCreatedAtAscIdAsc(
            UUID topicId, UUID userId);

    String SESSION_HISTORY_SELECT_AND_JOIN = """
            SELECT new com.aprovaflow.study.StudySessionResponse(
                ss.id,
                ss.topicId,
                t.name,
                s.id,
                s.name,
                s.colorHex,
                p.id,
                p.name,
                ss.studyType,
                ss.durationSeconds,
                ss.questionsAttempted,
                ss.questionsCorrect,
                ss.startedAt,
                ss.finishedAt,
                ss.createdAt
            )
            FROM StudySession ss
            JOIN Topic t ON t.id = ss.topicId AND t.userId = ss.userId
            JOIN Subject s ON s.id = t.subjectId AND s.userId = ss.userId
            JOIN StudyPlan p ON p.id = s.planId AND p.userId = ss.userId
            """;

    @Query(SESSION_HISTORY_SELECT_AND_JOIN + """
            WHERE ss.id = :sessionId
              AND ss.userId = :userId
            """)
    Optional<StudySessionResponse> findSessionHistoryRowByIdAndUserId(
            @Param("sessionId") UUID sessionId, @Param("userId") UUID userId);

    @Query(SESSION_HISTORY_SELECT_AND_JOIN + """
            WHERE ss.userId = :userId
              AND ss.finishedAt >= :fromInclusive
            ORDER BY ss.finishedAt DESC, ss.id DESC
            """)
    List<StudySessionResponse> findSessionHistoryRowsByUserIdFrom(
            @Param("userId") UUID userId, @Param("fromInclusive") Instant fromInclusive);

    @Query("""
            SELECT t.subjectId
            FROM StudySession ss
            JOIN Topic t ON t.id = ss.topicId AND t.userId = ss.userId
            JOIN Subject s ON s.id = t.subjectId AND s.userId = ss.userId
            WHERE ss.userId = :userId
              AND s.planId = :planId
            ORDER BY ss.finishedAt DESC, ss.createdAt DESC, ss.id DESC
            """)
    List<UUID> findStudiedSubjectIdsInPlanOrderByRecent(
            @Param("userId") UUID userId, @Param("planId") UUID planId, Pageable pageable);

    @Query("""
            SELECT COALESCE(SUM(ss.durationSeconds), 0L)
            FROM StudySession ss
            WHERE ss.userId = :userId
              AND ss.finishedAt >= :weekStart
              AND ss.finishedAt < :weekEndExclusive
            """)
    long sumDurationSecondsBetween(
            @Param("userId") UUID userId,
            @Param("weekStart") Instant weekStart,
            @Param("weekEndExclusive") Instant weekEndExclusive);

    @Query("""
            SELECT MIN(ss.finishedAt)
            FROM StudySession ss
            WHERE ss.userId = :userId
            """)
    Optional<Instant> findEarliestFinishedAtByUserId(@Param("userId") UUID userId);

    @Query("""
            SELECT new com.aprovaflow.study.SessionAnalyticsRow(
                s.id,
                s.name,
                s.colorHex,
                t.id,
                t.name,
                ss.studyType,
                ss.durationSeconds,
                ss.questionsAttempted,
                ss.questionsCorrect,
                ss.startedAt,
                ss.finishedAt
            )
            FROM StudySession ss
            JOIN Topic t ON t.id = ss.topicId AND t.userId = ss.userId
            JOIN Subject s ON s.id = t.subjectId AND s.userId = ss.userId
            WHERE ss.userId = :userId
              AND ss.finishedAt >= :rangeStart
              AND ss.finishedAt < :rangeEndExclusive
            ORDER BY ss.finishedAt ASC, ss.id ASC
            """)
    List<SessionAnalyticsRow> findAnalyticsRowsByUserIdAndFinishedAtBetween(
            @Param("userId") UUID userId,
            @Param("rangeStart") Instant rangeStart,
            @Param("rangeEndExclusive") Instant rangeEndExclusive);
}
