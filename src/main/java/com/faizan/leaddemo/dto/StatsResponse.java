package com.faizan.leaddemo.dto;

import com.faizan.leaddemo.model.LeadStatus;

import java.util.List;
import java.util.Map;

public record StatsResponse(
        long totalLeads,
        Map<LeadStatus, Long> byStatus,
        long todayLeads,
        long followUpsDueCount,
        List<LeadResponse> followUpsDue
) {
}
