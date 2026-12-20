package com.faizan.leaddemo.controller;

import com.faizan.leaddemo.dto.CreateLeadRequest;
import com.faizan.leaddemo.dto.LeadResponse;
import com.faizan.leaddemo.dto.StatsResponse;
import com.faizan.leaddemo.dto.StatusUpdateRequest;
import com.faizan.leaddemo.model.LeadStatus;
import com.faizan.leaddemo.service.LeadService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/leads")
public class LeadController {

    private final LeadService leadService;

    public LeadController(LeadService leadService) {
        this.leadService = leadService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LeadResponse createLead(@Valid @RequestBody CreateLeadRequest request) {
        return leadService.createLead(request);
    }

    @GetMapping
    public List<LeadResponse> listLeads(@RequestParam(required = false) LeadStatus status) {
        return leadService.listLeads(status);
    }

    // Declared before /{id} so "stats" is never treated as a lead id.
    @GetMapping("/stats")
    public StatsResponse stats() {
        return leadService.stats();
    }

    @GetMapping("/{id}")
    public LeadResponse getLead(@PathVariable Long id) {
        return leadService.getLead(id);
    }

    @PatchMapping("/{id}/status")
    public LeadResponse updateStatus(@PathVariable Long id,
                                     @Valid @RequestBody StatusUpdateRequest request) {
        return leadService.updateStatus(id, request);
    }
}
