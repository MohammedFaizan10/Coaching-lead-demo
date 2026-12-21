package com.faizan.leaddemo;

import com.faizan.leaddemo.model.Lead;
import com.faizan.leaddemo.model.LeadSource;
import com.faizan.leaddemo.repository.LeadRepository;
import com.faizan.leaddemo.service.WhatsAppSignatureVerifier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Stage 2 tests: real Meta WhatsApp Cloud API webhook.
 *
 * No access token / phone-number-id is configured here, so the Cloud API
 * client does a "simulated send" (logs only) — exactly like local testing
 * before Meta setup is finished. The app secret IS set, so every real
 * payload below must carry a valid X-Hub-Signature-256 header, like Meta's.
 */
@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "whatsapp.verify-token=test-verify-token",
        "whatsapp.app-secret=test-app-secret",
        "whatsapp.access-token=",
        "whatsapp.phone-number-id="
})
class WhatsAppWebhookTest {

    private static final String APP_SECRET = "test-app-secret";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LeadRepository leadRepository;

    @BeforeEach
    void clean() {
        leadRepository.deleteAll();
    }

    // ---------------------------------------------------------------
    // GET verification handshake
    // ---------------------------------------------------------------

    @Test
    void verifyWebhook_correctToken_returnsChallengeAsPlainText() throws Exception {
        mockMvc.perform(get("/api/webhooks/whatsapp")
                        .param("hub.mode", "subscribe")
                        .param("hub.verify_token", "test-verify-token")
                        .param("hub.challenge", "1234567890"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_PLAIN))
                .andExpect(content().string("1234567890"));
    }

    @Test
    void verifyWebhook_wrongToken_returns403() throws Exception {
        mockMvc.perform(get("/api/webhooks/whatsapp")
                        .param("hub.mode", "subscribe")
                        .param("hub.verify_token", "wrong-token")
                        .param("hub.challenge", "1234567890"))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------
    // Real Meta payload -> lead created
    // ---------------------------------------------------------------

    @Test
    void realMetaPayload_createsLeadWithProfileNameAndCourse() throws Exception {
        String body = metaTextPayload("wamid.TEST001", "919000000014",
                "Demo Student WA", "Hi, I want CA Foundation fees please");

        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Hub-Signature-256", signature(body))
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(content().string("EVENT_RECEIVED"));

        List<Lead> leads = leadRepository.findAll();
        assertEquals(1, leads.size());
        Lead lead = leads.get(0);
        assertEquals("Demo Student WA", lead.getStudentName());
        assertEquals("919000000014", lead.getPhone());
        assertEquals(LeadSource.WHATSAPP, lead.getSource());
        assertEquals("CA Foundation", lead.getCourseInterest());
        assertEquals("Hi, I want CA Foundation fees please", lead.getMessage());
    }

    @Test
    void realMetaPayload_duplicateMessageId_isDeduped() throws Exception {
        String body = metaTextPayload("wamid.TEST002", "919000000015",
                "Demo Student Dup", "NEET timings please");

        // Meta retries the exact same event twice.
        for (int i = 0; i < 2; i++) {
            mockMvc.perform(post("/api/webhooks/whatsapp")
                            .contentType(MediaType.APPLICATION_JSON)
                            .header("X-Hub-Signature-256", signature(body))
                            .content(body))
                    .andExpect(status().isOk());
        }

        assertEquals(1, leadRepository.count());
    }

    @Test
    void realMetaPayload_statusesOnly_isIgnored() throws Exception {
        String body = """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "123456789",
                    "changes": [{
                      "field": "messages",
                      "value": {
                        "messaging_product": "whatsapp",
                        "statuses": [{
                          "id": "wamid.TEST003",
                          "status": "delivered",
                          "timestamp": "1735689600",
                          "recipient_id": "919000000016"
                        }]
                      }
                    }]
                  }]
                }
                """;

        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Hub-Signature-256", signature(body))
                        .content(body))
                .andExpect(status().isOk());

        assertEquals(0, leadRepository.count());
    }

    @Test
    void realMetaPayload_badSignature_returns403AndNoLead() throws Exception {
        String body = metaTextPayload("wamid.TEST004", "919000000017",
                "Demo Student Bad", "Java course fees?");

        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Hub-Signature-256", "sha256=0000000000000000000000000000000000000000000000000000000000000000")
                        .content(body))
                .andExpect(status().isForbidden());

        assertEquals(0, leadRepository.count());
    }

    @Test
    void realMetaPayload_interactiveButtonReply_createsLead() throws Exception {
        String body = """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "123456789",
                    "changes": [{
                      "field": "messages",
                      "value": {
                        "messaging_product": "whatsapp",
                        "contacts": [{"profile": {"name": "Demo Student Btn"}, "wa_id": "919000000018"}],
                        "messages": [{
                          "from": "919000000018",
                          "id": "wamid.TEST005",
                          "timestamp": "1735689600",
                          "type": "interactive",
                          "interactive": {
                            "type": "button_reply",
                            "button_reply": {"id": "book_demo", "title": "Book free demo class"}
                          }
                        }]
                      }
                    }]
                  }]
                }
                """;

        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-Hub-Signature-256", signature(body))
                        .content(body))
                .andExpect(status().isOk());

        assertEquals(1, leadRepository.count());
        assertEquals("Book free demo class", leadRepository.findAll().get(0).getMessage());
    }

    // ---------------------------------------------------------------
    // Signature verifier unit test
    // ---------------------------------------------------------------

    @Test
    void signatureVerifier_acceptsValidAndRejectsTampered() {
        byte[] body = "{\"object\":\"whatsapp_business_account\"}".getBytes(StandardCharsets.UTF_8);
        String good = "sha256=" + WhatsAppSignatureVerifier.hmacSha256Hex(body, APP_SECRET);

        assertTrue(WhatsAppSignatureVerifier.isValid(body, good, APP_SECRET));
        assertFalse(WhatsAppSignatureVerifier.isValid(
                "{\"tampered\":true}".getBytes(StandardCharsets.UTF_8), good, APP_SECRET));
        assertFalse(WhatsAppSignatureVerifier.isValid(body, null, APP_SECRET));
        assertFalse(WhatsAppSignatureVerifier.isValid(body, good, ""));
    }

    // ---------------------------------------------------------------
    // Helpers
    // ---------------------------------------------------------------

    private String signature(String body) {
        return "sha256=" + WhatsAppSignatureVerifier.hmacSha256Hex(
                body.getBytes(StandardCharsets.UTF_8), APP_SECRET);
    }

    /** Realistic Meta Cloud API inbound text-message payload. */
    private String metaTextPayload(String messageId, String from, String profileName, String text) {
        return """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "123456789",
                    "changes": [{
                      "field": "messages",
                      "value": {
                        "messaging_product": "whatsapp",
                        "metadata": {
                          "display_phone_number": "15550000000",
                          "phone_number_id": "987654321"
                        },
                        "contacts": [{"profile": {"name": "%s"}, "wa_id": "%s"}],
                        "messages": [{
                          "from": "%s",
                          "id": "%s",
                          "timestamp": "1735689600",
                          "type": "text",
                          "text": {"body": "%s"}
                        }]
                      }
                    }]
                  }]
                }
                """.formatted(profileName, from, from, messageId, text);
    }
}
