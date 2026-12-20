package com.faizan.leaddemo.controller;

import com.faizan.leaddemo.dto.CreateLeadRequest;
import com.faizan.leaddemo.dto.LeadResponse;
import com.faizan.leaddemo.dto.WhatsAppWebhookRequest;
import com.faizan.leaddemo.dto.WhatsAppWebhookResponse;
import com.faizan.leaddemo.model.LeadSource;
import com.faizan.leaddemo.service.AutoReplyService;
import com.faizan.leaddemo.service.LeadService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Simulated WhatsApp enquiry webhook.
 *
 * Demo flow: a student messages the institute on WhatsApp -> this endpoint
 * creates a NEW lead and returns the instant auto-reply text plus an owner
 * alert. In production, the auto-reply would be sent back through the
 * WhatsApp Business Platform / a BSP, and the alert pushed to the owner
 * (WhatsApp/email). No real WhatsApp message is sent by this demo.
 */
@RestController
@RequestMapping("/api/webhooks/whatsapp")
public class WhatsAppWebhookController {

    private final LeadService leadService;
    private final AutoReplyService autoReplyService;

    public WhatsAppWebhookController(LeadService leadService, AutoReplyService autoReplyService) {
        this.leadService = leadService;
        this.autoReplyService = autoReplyService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public WhatsAppWebhookResponse receiveEnquiry(@Valid @RequestBody WhatsAppWebhookRequest request) {
        String name = (request.name() == null || request.name().isBlank())
                ? "WhatsApp enquiry"
                : request.name().trim();

        LeadResponse lead = leadService.createLead(new CreateLeadRequest(
                name,
                request.from().trim(),
                null,
                request.courseInterest(),
                LeadSource.WHATSAPP,
                request.message(),
                null,
                "Created from simulated WhatsApp webhook"
        ));

        String autoReply = autoReplyService.buildAutoReply(name, request.courseInterest());
        String ownerAlert = autoReplyService.buildOwnerAlert(name, request.from(), request.courseInterest());

        return new WhatsAppWebhookResponse(lead, autoReply, ownerAlert);
    }
}
