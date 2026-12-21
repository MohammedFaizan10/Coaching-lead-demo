package com.faizan.leaddemo.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

/**
 * Sends messages through Meta's WhatsApp Cloud API.
 *
 * Stage 2 (real workflow):
 *   POST https://graph.facebook.com/{version}/{phone-number-id}/messages
 *   Authorization: Bearer {access token}
 *   { "messaging_product": "whatsapp", "recipient_type": "individual",
 *     "to": "91XXXXXXXXXX", "type": "text", "text": { "body": "..." } }
 *
 * All values come from environment variables (see application.properties).
 * If the token or phone-number-id is not configured, this client only LOGS
 * a "simulated send" and returns gracefully, so the dashboard simulator and
 * local tests keep working with zero Meta setup.
 *
 * The access token is never logged.
 */
@Service
public class WhatsAppCloudApiClient {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppCloudApiClient.class);

    private final RestClient restClient;
    private final String accessToken;
    private final String phoneNumberId;
    private final String apiVersion;

    public WhatsAppCloudApiClient(
            @Value("${whatsapp.access-token:}") String accessToken,
            @Value("${whatsapp.phone-number-id:}") String phoneNumberId,
            @Value("${whatsapp.api-version:v23.0}") String apiVersion) {
        this.accessToken = accessToken == null ? "" : accessToken.trim();
        this.phoneNumberId = phoneNumberId == null ? "" : phoneNumberId.trim();
        this.apiVersion = (apiVersion == null || apiVersion.isBlank()) ? "v23.0" : apiVersion.trim();
        this.restClient = RestClient.create("https://graph.facebook.com");
    }

    /** True only when both env values needed for a real send are present. */
    public boolean isConfigured() {
        return !accessToken.isBlank() && !phoneNumberId.isBlank();
    }

    /**
     * Sends a plain-text WhatsApp message. This is a "service reply": it only
     * works inside the 24-hour customer service window (the student must have
     * messaged the business number first). Outside that window Meta requires
     * a pre-approved template message instead.
     *
     * Never throws: a failed send must not fail the webhook, otherwise Meta
     * keeps retrying the same event. Returns true if Meta accepted it (or if
     * the send was simulated locally).
     */
    public boolean sendTextMessage(String to, String body) {
        if (!isConfigured()) {
            log.info("[WhatsApp simulated send] to={} body={}", to, body);
            return true;
        }

        Map<String, Object> payload = Map.of(
                "messaging_product", "whatsapp",
                "recipient_type", "individual",
                "to", to,
                "type", "text",
                "text", Map.of("body", body)
        );

        try {
            String response = restClient.post()
                    .uri("/{version}/{phoneNumberId}/messages", apiVersion, phoneNumberId)
                    .header("Authorization", "Bearer " + accessToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload)
                    .retrieve()
                    .body(String.class);
            log.info("[WhatsApp sent] to={} response={}", to, response);
            return true;
        } catch (RestClientException ex) {
            // Log Meta's error (e.g. 131030 recipient not in allowed list,
            // expired token) but swallow it: webhook still answers 200.
            log.error("[WhatsApp send failed] to={} error={}", to, ex.getMessage());
            return false;
        }
    }
}
