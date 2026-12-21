package com.faizan.leaddemo.controller;

import com.faizan.leaddemo.dto.CreateLeadRequest;
import com.faizan.leaddemo.dto.LeadResponse;
import com.faizan.leaddemo.dto.WhatsAppWebhookRequest;
import com.faizan.leaddemo.dto.WhatsAppWebhookResponse;
import com.faizan.leaddemo.model.LeadSource;
import com.faizan.leaddemo.service.AutoReplyService;
import com.faizan.leaddemo.service.LeadService;
import com.faizan.leaddemo.service.WhatsAppCloudApiClient;
import com.faizan.leaddemo.service.WhatsAppSignatureVerifier;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * WhatsApp webhook — simulated AND real Meta Cloud API, same path.
 *
 * GET  /api/webhooks/whatsapp   Meta verification handshake (Stage 2).
 *      Meta calls this once when you save the callback URL in the App
 *      Dashboard, with hub.mode=subscribe, hub.verify_token=<your token>
 *      and hub.challenge=<random>. If the token matches ours we echo the
 *      challenge back as plain text; otherwise 403.
 *
 * POST /api/webhooks/whatsapp   Two payload shapes:
 *      1. Real Meta payload: { "object": "whatsapp_business_account",
 *         "entry": [ { "changes": [ { "value": { "contacts": [...],
 *         "messages": [...] } } ] } ] }
 *         -> verify signature, dedupe by message id, create lead,
 *            send the auto-reply back through the Cloud API, answer 200.
 *      2. Simulated payload (dashboard simulator / curl):
 *         { "from": "...", "name": "...", "message": "...",
 *           "courseInterest": "..." }
 *         -> create lead, return lead + suggested auto-reply + owner alert
 *            with 201, exactly like Stage 1.
 */
@RestController
@RequestMapping("/api/webhooks/whatsapp")
public class WhatsAppWebhookController {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookController.class);

    /**
     * Simple course keyword detection for real messages. The student writes
     * free text ("Hi, CA Foundation fees?"), so we look for known course
     * keywords; if none match, the (truncated) message itself becomes the
     * course interest so nothing is lost. Production version: let a
     * counsellor/AI classify, or use WhatsApp list buttons for course choice.
     */
    private static final List<Map.Entry<Pattern, String>> COURSE_KEYWORDS = List.of(
            Map.entry(Pattern.compile("\\bCA\\s+Foundation\\b", Pattern.CASE_INSENSITIVE), "CA Foundation"),
            Map.entry(Pattern.compile("\\bCA\\s+Intermediate\\b|\\bCA\\s+Inter\\b", Pattern.CASE_INSENSITIVE), "CA Intermediate"),
            Map.entry(Pattern.compile("\\bCA\\s+Final\\b", Pattern.CASE_INSENSITIVE), "CA Final"),
            Map.entry(Pattern.compile("\\bCMA\\b", Pattern.CASE_INSENSITIVE), "CMA"),
            Map.entry(Pattern.compile("\\bCS\\b", Pattern.CASE_INSENSITIVE), "CS"),
            Map.entry(Pattern.compile("\\bCA\\b", Pattern.CASE_INSENSITIVE), "CA"),
            Map.entry(Pattern.compile("\\bNEET\\b", Pattern.CASE_INSENSITIVE), "NEET"),
            Map.entry(Pattern.compile("\\bIIT[- ]?JEE\\b|\\bJEE\\b", Pattern.CASE_INSENSITIVE), "IIT-JEE"),
            Map.entry(Pattern.compile("\\bSpring\\s+Boot\\b", Pattern.CASE_INSENSITIVE), "Spring Boot"),
            Map.entry(Pattern.compile("\\bJava\\b", Pattern.CASE_INSENSITIVE), "Java"),
            Map.entry(Pattern.compile("\\bPython\\b", Pattern.CASE_INSENSITIVE), "Python"),
            Map.entry(Pattern.compile("\\bSSC\\b", Pattern.CASE_INSENSITIVE), "SSC"),
            Map.entry(Pattern.compile("\\bBanking\\b", Pattern.CASE_INSENSITIVE), "Banking")
    );

    private final LeadService leadService;
    private final AutoReplyService autoReplyService;
    private final WhatsAppCloudApiClient whatsAppClient;
    private final ObjectMapper objectMapper;
    private final String verifyToken;
    private final String appSecret;

    /**
     * Idempotency: Meta retries a webhook if we are slow or answer non-200,
     * so the same message id (wamid...) can arrive more than once. We remember
     * processed ids and skip duplicates (no second lead, no second reply).
     * In-memory is fine for this demo; production should store the message id
     * in a DB column with a UNIQUE constraint so it survives restarts.
     */
    private final Set<String> processedMessageIds = ConcurrentHashMap.newKeySet();

    public WhatsAppWebhookController(
            LeadService leadService,
            AutoReplyService autoReplyService,
            WhatsAppCloudApiClient whatsAppClient,
            ObjectMapper objectMapper,
            @Value("${whatsapp.verify-token:faizan-demo-verify}") String verifyToken,
            @Value("${whatsapp.app-secret:}") String appSecret) {
        this.leadService = leadService;
        this.autoReplyService = autoReplyService;
        this.whatsAppClient = whatsAppClient;
        this.objectMapper = objectMapper;
        this.verifyToken = verifyToken;
        this.appSecret = appSecret == null ? "" : appSecret.trim();
    }

    // ------------------------------------------------------------------
    // GET: Meta webhook verification handshake
    // ------------------------------------------------------------------
    @GetMapping
    public ResponseEntity<String> verifyWebhook(
            @RequestParam(name = "hub.mode", required = false) String mode,
            @RequestParam(name = "hub.verify_token", required = false) String token,
            @RequestParam(name = "hub.challenge", required = false) String challenge) {

        if ("subscribe".equals(mode) && verifyToken.equals(token) && challenge != null) {
            log.info("[WhatsApp webhook] verification succeeded");
            return ResponseEntity.ok()
                    .contentType(MediaType.TEXT_PLAIN)
                    .body(challenge);
        }
        log.warn("[WhatsApp webhook] verification failed (mode={})", mode);
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Verification failed");
    }

    // ------------------------------------------------------------------
    // POST: real Meta events + simulated dashboard payloads
    // ------------------------------------------------------------------
    @PostMapping
    public ResponseEntity<?> receive(
            @RequestBody byte[] rawBody,
            @RequestHeader(name = "X-Hub-Signature-256", required = false) String signature) throws IOException {

        JsonNode root = objectMapper.readTree(rawBody);

        if ("whatsapp_business_account".equals(root.path("object").asText())) {
            return receiveRealMetaEvent(rawBody, root, signature);
        }
        return receiveSimulatedEnquiry(root);
    }

    private ResponseEntity<?> receiveRealMetaEvent(byte[] rawBody, JsonNode root, String signature) {
        // 1) Signature check — only Meta knows the app secret.
        if (appSecret.isBlank()) {
            log.warn("[WhatsApp webhook] WHATSAPP_APP_SECRET not configured — "
                    + "accepting without signature check (local test only!)");
        } else if (!WhatsAppSignatureVerifier.isValid(rawBody, signature, appSecret)) {
            log.warn("[WhatsApp webhook] signature mismatch — rejecting");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Invalid signature");
        }

        // 2) Walk entry[] -> changes[] -> value { contacts[], messages[], statuses[] }
        for (JsonNode entry : root.path("entry")) {
            for (JsonNode change : entry.path("changes")) {
                JsonNode value = change.path("value");

                // Delivery/read receipts arrive as value.statuses with no
                // messages — acknowledge and ignore them.
                JsonNode messages = value.path("messages");
                if (!messages.isArray() || messages.isEmpty()) {
                    continue;
                }

                for (JsonNode message : messages) {
                    handleIncomingMessage(value, message);
                }
            }
        }

        // Always 200 for a valid Meta event, even if a send failed inside,
        // otherwise Meta retries and the student gets duplicate replies.
        return ResponseEntity.ok()
                .contentType(MediaType.TEXT_PLAIN)
                .body("EVENT_RECEIVED");
    }

    private void handleIncomingMessage(JsonNode value, JsonNode message) {
        String messageId = message.path("id").asText("");
        String from = message.path("from").asText("");
        String text = extractText(message);

        if (from.isBlank() || text == null || text.isBlank()) {
            // Image/audio/sticker etc. — nothing to auto-reply to yet.
            log.info("[WhatsApp webhook] ignoring non-text message type={} from={}",
                    message.path("type").asText(), from);
            return;
        }

        // 3) Idempotency — skip Meta retries of the same message.
        if (!messageId.isBlank() && !processedMessageIds.add(messageId)) {
            log.info("[WhatsApp webhook] duplicate message id={} — skipping", messageId);
            return;
        }

        String name = profileName(value, from);
        String courseInterest = extractCourseInterest(text);

        LeadResponse lead = leadService.createLead(new CreateLeadRequest(
                truncate(name, 120),
                truncate(from, 20),
                null,
                courseInterest,
                LeadSource.WHATSAPP,
                truncate(text, 2000),
                null,
                "Created from real WhatsApp Cloud API webhook"
                        + (messageId.isBlank() ? "" : " (message id " + messageId + ")")
        ));

        // 4) Instant auto-reply back through the Cloud API. The student just
        // messaged us, so we are inside the 24-hour service window and a
        // plain-text reply is allowed.
        String autoReply = autoReplyService.buildAutoReply(name, courseInterest);
        boolean sent = whatsAppClient.sendTextMessage(from, autoReply);

        log.info("[WhatsApp webhook] lead #{} created for {} ({}) course={} autoReplySent={}",
                lead.id(), name, from, courseInterest, sent);
        log.info("[Owner alert] {}", autoReplyService.buildOwnerAlert(name, from, courseInterest));
    }

    /** Text body for text messages; title/text for button & interactive replies. */
    private String extractText(JsonNode message) {
        String type = message.path("type").asText("");
        return switch (type) {
            case "text" -> message.path("text").path("body").asText(null);
            case "button" -> message.path("button").path("text").asText(null);
            case "interactive" -> {
                JsonNode interactive = message.path("interactive");
                String title = interactive.path("button_reply").path("title").asText(null);
                yield (title != null) ? title
                        : interactive.path("list_reply").path("title").asText(null);
            }
            default -> null;
        };
    }

    /** contacts[].profile.name for the sender, matched by wa_id. */
    private String profileName(JsonNode value, String from) {
        String fallback = null;
        for (JsonNode contact : value.path("contacts")) {
            String name = contact.path("profile").path("name").asText(null);
            if (name == null || name.isBlank()) {
                continue;
            }
            if (from.equals(contact.path("wa_id").asText())) {
                return name.trim();
            }
            fallback = name.trim();
        }
        return (fallback != null) ? fallback : "WhatsApp enquiry";
    }

    private String extractCourseInterest(String text) {
        for (Map.Entry<Pattern, String> keyword : COURSE_KEYWORDS) {
            if (keyword.getKey().matcher(text).find()) {
                return keyword.getValue();
            }
        }
        return truncate(text.trim(), 120);
    }

    // ------------------------------------------------------------------
    // Simulated payload (Stage 1 behaviour, dashboard simulator)
    // ------------------------------------------------------------------
    private ResponseEntity<?> receiveSimulatedEnquiry(JsonNode root) throws IOException {
        WhatsAppWebhookRequest request = objectMapper.treeToValue(root, WhatsAppWebhookRequest.class);

        if (request.from() == null || request.from().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "from (sender phone) is required"));
        }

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

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new WhatsAppWebhookResponse(lead, autoReply, ownerAlert));
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }
}
