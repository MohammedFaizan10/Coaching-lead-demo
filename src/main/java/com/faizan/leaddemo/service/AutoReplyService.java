package com.faizan.leaddemo.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Builds the instant first reply an institute would send on WhatsApp.
 *
 * Fees, timings and demo-class details are configurable
 * (see application.properties: institute.*). Stage 2 defaults are realistic
 * DEMO values for the fictional "Demo Coaching Institute" so the reply on
 * Faizan's own phone looks real while testing. Replace them with the
 * client's real details before any client use.
 */
@Service
public class AutoReplyService {

    private final String instituteName;
    private final String feesInfo;
    private final String timingsInfo;
    private final String demoClassInfo;
    private final String contactInfo;

    public AutoReplyService(
            @Value("${institute.name:Demo Coaching Institute, Hyderabad (Demo)}") String instituteName,
            @Value("${institute.fees-info:CA Foundation Rs 45,000/year (demo fees, instalments available)}") String feesInfo,
            @Value("${institute.timings-info:Morning 7-11 AM, Evening 4-8 PM (demo timings)}") String timingsInfo,
            @Value("${institute.demo-class-info:Free 3-day demo class (demo)}") String demoClassInfo,
            @Value("${institute.contact-info:this WhatsApp number (demo)}") String contactInfo) {
        this.instituteName = instituteName;
        this.feesInfo = feesInfo;
        this.timingsInfo = timingsInfo;
        this.demoClassInfo = demoClassInfo;
        this.contactInfo = contactInfo;
    }

    public String buildAutoReply(String studentName, String courseInterest) {
        String name = (studentName == null || studentName.isBlank()) ? "there" : firstName(studentName);
        String course = (courseInterest == null || courseInterest.isBlank())
                ? "our courses"
                : courseInterest.trim();

        return """
                Hi %s, thanks for contacting %s!
                You asked about: %s
                Fees: %s
                Batch timings: %s
                Demo class: %s
                Reply with your preferred demo day and our counsellor will confirm your seat.
                For anything urgent, reach us at %s.""".formatted(
                name, instituteName, course, feesInfo, timingsInfo, demoClassInfo, contactInfo);
    }

    public String buildOwnerAlert(String studentName, String phone, String courseInterest) {
        String course = (courseInterest == null || courseInterest.isBlank())
                ? "general enquiry"
                : courseInterest.trim();
        String name = (studentName == null || studentName.isBlank()) ? "Unknown student" : studentName.trim();
        return "New lead: " + name + " (" + phone + ") interested in " + course
                + ". Auto-reply sent; please follow up within 30 minutes.";
    }

    private String firstName(String fullName) {
        return fullName.trim().split("\\s+")[0];
    }
}
