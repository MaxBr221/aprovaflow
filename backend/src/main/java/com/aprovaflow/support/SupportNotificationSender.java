package com.aprovaflow.support;

public interface SupportNotificationSender {

    void sendNewTicketAlert(SupportTicket ticket);

    void sendAdminReplyToRequester(SupportTicket ticket);
}
