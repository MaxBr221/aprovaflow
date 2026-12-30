package com.aprovaflow.plan;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StudyPlanRepository extends JpaRepository<StudyPlan, UUID> {

    Optional<StudyPlan> findByIdAndUserId(UUID id, UUID userId);

    List<StudyPlan> findAllByUserIdOrderByCreatedAtDescIdDesc(UUID userId);

    List<StudyPlan> findAllByUserIdOrderByActiveDescCreatedAtDescIdDesc(UUID userId);

    Optional<StudyPlan> findByUserIdAndActiveTrue(UUID userId);

    boolean existsByUserIdAndActiveTrue(UUID userId);

    long countByUserId(UUID userId);
}
