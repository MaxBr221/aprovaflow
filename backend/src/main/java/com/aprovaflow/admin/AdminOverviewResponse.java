package com.aprovaflow.admin;

public record AdminOverviewResponse(
        long totalUsers,
        long paidProUsers,
        long courtesyProUsers,
        long freeUsers,
        long openTickets,
        long inProgressTickets,
        long resolvedTickets,
        long aiRequestsThisMonth) {}
