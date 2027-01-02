package com.aprovaflow.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LoggingSupportNotificationSender implements SupportNotificationSender {

    private static final Logger log = LoggerFactory.getLogger(LoggingSupportNotificationSender.class);

    @Override
    public void sendNewTicketAlert(SupportTicket ticket) {
        log.info(
                "[DEV SUPPORT TICKET] id={} category={} from={} <{}> subject=\"{}\"",
                ticket.getId(),
                ticket.getCategory(),
                ticket.getRequesterName(),
                ticket.getRequesterEmail(),
                ticket.getSubject());
    }
}
