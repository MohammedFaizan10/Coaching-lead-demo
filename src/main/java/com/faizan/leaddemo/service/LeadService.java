package com.faizan.leaddemo.service;

import com.faizan.leaddemo.dto.CreateLeadRequest;
import com.faizan.leaddemo.dto.LeadResponse;
import com.faizan.leaddemo.dto.StatsResponse;
import com.faizan.leaddemo.dto.StatusUpdateRequest;
import com.faizan.leaddemo.model.Lead;
import com.faizan.leaddemo.model.LeadSource;
import com.faizan.leaddemo.model.LeadStatus;
import com.faizan.leaddemo.repository.LeadRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Service
public class LeadService {

    private final LeadRepository leadRepository;

    public LeadService(LeadRepository leadRepository) {
        this.leadRepository = leadRepository;
    }

    @Transactional
    public LeadResponse createLead(CreateLeadRequest request) {
        Lead lead = new Lead();
        lead.setStudentName(request.studentName().trim());
        lead.setPhone(request.phone().trim());
        lead.setEmail(request.email());
        lead.setCourseInterest(request.courseInterest());
        lead.setSource(request.source() != null ? request.source() : LeadSource.WEBSITE);
        lead.setStatus(LeadStatus.NEW);
        lead.setMessage(request.message());
        lead.setFollowUpAt(request.followUpAt());
        lead.setNotes(request.notes());
        return LeadResponse.from(leadRepository.save(lead));
    }

    @Transactional(readOnly = true)
    public List<LeadResponse> listLeads(LeadStatus status) {
        List<Lead> leads = (status == null)
                ? leadRepository.findAllByOrderByCreatedAtDesc()
                : leadRepository.findByStatusOrderByCreatedAtDesc(status);
        return leads.stream().map(LeadResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public LeadResponse getLead(Long id) {
        return LeadResponse.from(findOrThrow(id));
    }

    @Transactional
    public LeadResponse updateStatus(Long id, StatusUpdateRequest request) {
        Lead lead = findOrThrow(id);
        lead.setStatus(request.status());
        if (request.followUpAt() != null) {
            lead.setFollowUpAt(request.followUpAt());
        } else if (request.status() == LeadStatus.CONTACTED || request.status() == LeadStatus.DEMO_BOOKED) {
            // Keep the pipeline moving: next follow-up in 2 days unless set explicitly.
            lead.setFollowUpAt(LocalDateTime.now().plusDays(2));
        }
        if (request.notes() != null && !request.notes().isBlank()) {
            lead.setNotes(request.notes());
        }
        return LeadResponse.from(leadRepository.save(lead));
    }

    @Transactional(readOnly = true)
    public StatsResponse stats() {
        Map<LeadStatus, Long> byStatus = new EnumMap<>(LeadStatus.class);
        for (LeadStatus status : LeadStatus.values()) {
            byStatus.put(status, leadRepository.countByStatus(status));
        }

        LocalDate today = LocalDate.now();
        long todayLeads = leadRepository.countByCreatedAtBetween(
                today.atStartOfDay(), today.plusDays(1).atStartOfDay().minusNanos(1));

        List<LeadResponse> followUpsDue = leadRepository
                .findByFollowUpAtLessThanEqualAndStatusNotInOrderByFollowUpAtAsc(
                        LocalDateTime.now(), List.of(LeadStatus.ENROLLED, LeadStatus.LOST))
                .stream().map(LeadResponse::from).toList();

        return new StatsResponse(
                leadRepository.count(),
                byStatus,
                todayLeads,
                followUpsDue.size(),
                followUpsDue
        );
    }

    private Lead findOrThrow(Long id) {
        return leadRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Lead not found: " + id));
    }
}
