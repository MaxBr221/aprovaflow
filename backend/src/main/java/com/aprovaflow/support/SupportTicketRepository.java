package com.aprovaflow.support;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, UUID> {

    List<SupportTicket> findAllByUserIdOrderByCreatedAtDescIdDesc(UUID userId);

    List<SupportTicket> findAllByOrderByCreatedAtDescIdDesc();

    List<SupportTicket> findAllByStatusOrderByCreatedAtDescIdDesc(SupportTicketStatus status);

    long countByStatus(SupportTicketStatus status);
}
