package com.faizan.leaddemo.dto;

import com.faizan.leaddemo.model.LeadStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record StatusUpdateRequest(
        @NotNull(message = "status is required")
        LeadStatus status,

        LocalDateTime followUpAt,

        @Size(max = 2000)
        String notes
) {
}
