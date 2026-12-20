package com.faizan.leaddemo.dto;

public record WhatsAppWebhookResponse(
        LeadResponse lead,
        String suggestedAutoReply,
        String ownerAlert
) {
}
