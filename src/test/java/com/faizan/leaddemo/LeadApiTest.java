package com.faizan.leaddemo;

import com.faizan.leaddemo.repository.LeadRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class LeadApiTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private LeadRepository leadRepository;

    @BeforeEach
    void clean() {
        leadRepository.deleteAll();
    }

    @Test
    void createLead_thenListAndFetch() throws Exception {
        String body = """
                {
                  "studentName": "Demo Student X",
                  "phone": "9000000010",
                  "email": "demo.x@example.com",
                  "courseInterest": "NEET Long Term",
                  "source": "WHATSAPP",
                  "message": "Fees please?"
                }
                """;

        String response = mockMvc.perform(post("/api/leads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.studentName").value("Demo Student X"))
                .andExpect(jsonPath("$.status").value("NEW"))
                .andExpect(jsonPath("$.source").value("WHATSAPP"))
                .andReturn().getResponse().getContentAsString();

        long id = leadRepository.findAll().get(0).getId();

        mockMvc.perform(get("/api/leads"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        mockMvc.perform(get("/api/leads?status=NEW"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));

        mockMvc.perform(get("/api/leads?status=ENROLLED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mockMvc.perform(get("/api/leads/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.phone").value("9000000010"));

        org.junit.jupiter.api.Assertions.assertTrue(response.contains("Demo Student X"));
    }

    @Test
    void createLead_validationFailsWithoutNameAndPhone() throws Exception {
        mockMvc.perform(post("/api/leads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void updateStatus_movesLeadThroughPipeline() throws Exception {
        mockMvc.perform(post("/api/leads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentName":"Demo Student Y","phone":"9000000011","courseInterest":"CA Foundation"}
                                """))
                .andExpect(status().isCreated());

        long id = leadRepository.findAll().get(0).getId();

        mockMvc.perform(patch("/api/leads/" + id + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DEMO_BOOKED","notes":"Demo booked for Saturday"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEMO_BOOKED"))
                .andExpect(jsonPath("$.notes").value("Demo booked for Saturday"));
    }

    @Test
    void stats_countsByStatusTodayAndFollowUpsDue() throws Exception {
        // One fresh lead (follow-up defaults to tomorrow -> not due)
        mockMvc.perform(post("/api/leads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentName":"Demo Fresh","phone":"9000000012"}
                                """))
                .andExpect(status().isCreated());

        // One lead whose follow-up is already due
        mockMvc.perform(post("/api/leads")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"studentName":"Demo Due","phone":"9000000013","followUpAt":"2020-01-01T10:00:00"}
                                """))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/leads/stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalLeads").value(2))
                .andExpect(jsonPath("$.byStatus.NEW").value(2))
                .andExpect(jsonPath("$.byStatus.ENROLLED").value(0))
                .andExpect(jsonPath("$.todayLeads").value(2))
                .andExpect(jsonPath("$.followUpsDueCount").value(1))
                .andExpect(jsonPath("$.followUpsDue[0].studentName").value("Demo Due"));
    }

    @Test
    void whatsappWebhook_createsLeadAndReturnsAutoReply() throws Exception {
        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "from": "9000000014",
                                  "name": "Demo Student Z",
                                  "message": "Hi, NEET fees and timings?",
                                  "courseInterest": "NEET Long Term"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lead.studentName").value("Demo Student Z"))
                .andExpect(jsonPath("$.lead.source").value("WHATSAPP"))
                .andExpect(jsonPath("$.lead.status").value("NEW"))
                .andExpect(jsonPath("$.suggestedAutoReply", containsString("NEET Long Term")))
                .andExpect(jsonPath("$.suggestedAutoReply", containsString("Demo Coaching Institute")))
                .andExpect(jsonPath("$.ownerAlert", containsString("New lead")));
    }
}
