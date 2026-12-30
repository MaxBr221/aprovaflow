package com.aprovaflow.plan;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SubjectRepository extends JpaRepository<Subject, UUID> {

    Optional<Subject> findByIdAndUserId(UUID id, UUID userId);

    Optional<Subject> findByIdAndPlanIdAndUserId(UUID id, UUID planId, UUID userId);

    List<Subject> findAllByPlanIdAndUserIdOrderByCycleOrderAscIdAsc(UUID planId, UUID userId);
}
