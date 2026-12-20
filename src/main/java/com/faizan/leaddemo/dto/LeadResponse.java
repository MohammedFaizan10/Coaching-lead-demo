package com.faizan.leaddemo.dto;

import com.faizan.leaddemo.model.Lead;
import com.faizan.leaddemo.model.LeadSource;
import com.faizan.leaddemo.model.LeadStatus;

import java.time.LocalDateTime;

public record LeadResponse(
        Long id,
        String studentName,
        String phone,
        String email,
        String courseInterest,
        LeadSource source,
        LeadStatus status,
        String message,
        LocalDateTime createdAt,
        LocalDateTime followUpAt,
        String notes
) {
    public static LeadResponse from(Lead lead) {
        return new LeadResponse(
                lead.getId(),
                lead.getStudentName(),
                lead.getPhone(),
                lead.getEmail(),
                lead.getCourseInterest(),
                lead.getSource(),
                lead.getStatus(),
                lead.getMessage(),
                lead.getCreatedAt(),
                lead.getFollowUpAt(),
                lead.getNotes()
        );
    }
}
