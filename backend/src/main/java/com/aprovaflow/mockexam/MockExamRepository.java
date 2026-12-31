package com.aprovaflow.mockexam;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MockExamRepository extends JpaRepository<MockExam, UUID> {

    Optional<MockExam> findByIdAndUserId(UUID id, UUID userId);

    List<MockExam> findAllByUserIdAndPlanIdOrderByTakenOnAscCreatedAtAscIdAsc(
            UUID userId, UUID planId);
}
