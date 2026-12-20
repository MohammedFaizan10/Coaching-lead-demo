package com.faizan.leaddemo.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Simulated WhatsApp enquiry payload.
 * In production this maps to the WhatsApp Business Platform webhook format
 * (or a BSP such as Twilio / Interakt / Wati); the shape here is kept simple
 * so the demo can be triggered with curl.
 */
public record WhatsAppWebhookRequest(
        @NotBlank(message = "from (sender phone) is required")
        @Size(max = 20)
        String from,

        @Size(max = 120)
        String name,

        @Size(max = 2000)
        String message,

        @Size(max = 120)
        String courseInterest
) {
}
