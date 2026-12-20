package com.faizan.leaddemo.dto;

import com.faizan.leaddemo.model.LeadSource;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record CreateLeadRequest(
        @NotBlank(message = "studentName is required")
        @Size(max = 120)
        String studentName,

        @NotBlank(message = "phone is required")
        @Size(max = 20)
        String phone,

        @Email(message = "email must be valid")
        String email,

        @Size(max = 120)
        String courseInterest,

        LeadSource source,

        @Size(max = 2000)
        String message,

        LocalDateTime followUpAt,

        @Size(max = 2000)
        String notes
) {
}
