package com.aprovaflow.ai;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AiUsageLogRepository extends JpaRepository<AiUsageLog, UUID> {

    @Query("""
            SELECT COUNT(l) FROM AiUsageLog l
            WHERE l.userId = :userId
              AND l.usageMonth = :usageMonth
              AND l.operation = :operation
              AND (l.status = com.aprovaflow.ai.AiUsageStatus.COMPLETED
                   OR (l.status = com.aprovaflow.ai.AiUsageStatus.PENDING
                       AND l.createdAt >= :pendingCutoff))
            """)
    long countActiveUsage(
            @Param("userId") UUID userId,
            @Param("usageMonth") String usageMonth,
            @Param("operation") AiOperation operation,
            @Param("pendingCutoff") Instant pendingCutoff);

    @Query("""
            SELECT l.operation AS operation, COUNT(l) AS activeCount
            FROM AiUsageLog l
            WHERE l.userId = :userId
              AND l.usageMonth = :usageMonth
              AND (l.status = com.aprovaflow.ai.AiUsageStatus.COMPLETED
                   OR (l.status = com.aprovaflow.ai.AiUsageStatus.PENDING
                       AND l.createdAt >= :pendingCutoff))
            GROUP BY l.operation
            """)
    List<OperationUsageProjection> countActiveUsageByMonth(
            @Param("userId") UUID userId,
            @Param("usageMonth") String usageMonth,
            @Param("pendingCutoff") Instant pendingCutoff);

    interface OperationUsageProjection {
        AiOperation getOperation();

        long getActiveCount();
    }

    @Query("""
            SELECT COUNT(l) FROM AiUsageLog l
            WHERE l.usageMonth = :usageMonth
              AND l.status = com.aprovaflow.ai.AiUsageStatus.COMPLETED
            """)
    long countCompletedInMonth(@Param("usageMonth") String usageMonth);
}
