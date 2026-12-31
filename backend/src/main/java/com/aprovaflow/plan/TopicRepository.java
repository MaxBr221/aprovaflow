package com.aprovaflow.plan;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TopicRepository extends JpaRepository<Topic, UUID> {

    Optional<Topic> findByIdAndUserId(UUID id, UUID userId);

    Optional<Topic> findByIdAndSubjectIdAndUserId(UUID id, UUID subjectId, UUID userId);

    List<Topic> findAllBySubjectIdAndUserIdOrderBySortOrderAscIdAsc(UUID subjectId, UUID userId);

    @Query("""
            SELECT COUNT(t)
            FROM Topic t
            JOIN Subject s ON s.id = t.subjectId AND s.userId = t.userId
            WHERE s.planId = :planId
              AND t.userId = :userId
            """)
    long countTotalByPlanIdAndUserId(
            @Param("planId") UUID planId, @Param("userId") UUID userId);

    @Query("""
            SELECT t
            FROM Topic t
            JOIN Subject s ON s.id = t.subjectId AND s.userId = t.userId
            WHERE s.planId = :planId
              AND t.userId = :userId
              AND t.completed = FALSE
            ORDER BY s.cycleOrder ASC, s.id ASC, t.sortOrder ASC, t.id ASC
            """)
    List<Topic> findPendingByPlanIdAndUserId(
            @Param("planId") UUID planId, @Param("userId") UUID userId);
}
