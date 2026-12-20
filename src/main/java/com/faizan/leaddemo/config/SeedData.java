package com.faizan.leaddemo.config;

import com.faizan.leaddemo.model.Lead;
import com.faizan.leaddemo.model.LeadSource;
import com.faizan.leaddemo.model.LeadStatus;
import com.faizan.leaddemo.repository.LeadRepository;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.LocalDateTime;

/**
 * Fictional demo data for "Demo Coaching Institute, Hyderabad".
 * All names and phone numbers are made up for the demo — no real people.
 * Seeds only when the leads table is empty, so restarts don't duplicate.
 */
@Configuration
public class SeedData {

    @Bean
    CommandLineRunner seedLeads(LeadRepository repository) {
        return args -> {
            if (repository.count() > 0) {
                return;
            }
            LocalDateTime now = LocalDateTime.now();

            repository.save(lead("Demo Student A", "9000000001", "demo.a@example.com",
                    "NEET Long Term", LeadSource.WHATSAPP, LeadStatus.NEW,
                    "Hi, what are the fees and timings for NEET long term?",
                    now.minusHours(2), now.minusHours(1), "Auto-reply sent. Awaiting counsellor call."));

            repository.save(lead("Demo Student B", "9000000002", "demo.b@example.com",
                    "IIT-JEE Foundation", LeadSource.WEBSITE, LeadStatus.CONTACTED,
                    "Interested in JEE foundation batch for Class 11.",
                    now.minusDays(1), now.minusHours(3), "Spoke to parent. Asked for fee structure on WhatsApp."));

            repository.save(lead("Demo Student C", "9000000003", null,
                    "CA Foundation", LeadSource.WALKIN, LeadStatus.DEMO_BOOKED,
                    "Walked in with parent. Wants demo class this week.",
                    now.minusDays(2), now.plusDays(1), "Demo class booked (demo data)."));

            repository.save(lead("Demo Student D", "9000000004", "demo.d@example.com",
                    "NEET Long Term", LeadSource.WHATSAPP, LeadStatus.ENROLLED,
                    "Please share admission process.",
                    now.minusDays(5), now.plusDays(7), "Enrolled (demo data)."));

            repository.save(lead("Demo Student E", "9000000005", null,
                    "SSC / Banking", LeadSource.WEBSITE, LeadStatus.LOST,
                    "Looking for SSC coaching near home.",
                    now.minusDays(6), now.minusDays(4), "Joined another institute (demo data)."));

            repository.save(lead("Demo Student F", "9000000006", "demo.f@example.com",
                    "IIT-JEE Advanced", LeadSource.WHATSAPP, LeadStatus.NEW,
                    "Is there a dropper batch starting this month?",
                    now.minusMinutes(35), now.plusHours(5), "Auto-reply sent."));
        };
    }

    private Lead lead(String name, String phone, String email, String course,
                      LeadSource source, LeadStatus status, String message,
                      LocalDateTime createdAt, LocalDateTime followUpAt, String notes) {
        Lead lead = new Lead();
        lead.setStudentName(name);
        lead.setPhone(phone);
        lead.setEmail(email);
        lead.setCourseInterest(course);
        lead.setSource(source);
        lead.setStatus(status);
        lead.setMessage(message);
        lead.setCreatedAt(createdAt);
        lead.setFollowUpAt(followUpAt);
        lead.setNotes(notes);
        return lead;
    }
}
