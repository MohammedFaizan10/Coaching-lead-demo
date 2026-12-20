package com.faizan.leaddemo.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Builds the instant first reply an institute would send on WhatsApp.
 *
 * Fees, timings and demo-class details are CONFIGURABLE placeholders
 * (see application.properties: institute.*). Replace them with the
 * institute's real details before any client use — never send a
 * placeholder to a real student.
 */
@Service
public class AutoReplyService {

    private final String instituteName;
    private final String feesInfo;
    private final String timingsInfo;
    private final String demoClassInfo;
    private final String contactInfo;

    public AutoReplyService(
            @Value("${institute.name:Demo Coaching Institute, Hyderabad}") String instituteName,
            @Value("${institute.fees-info:[CONFIGURE: course fees]}") String feesInfo,
            @Value("${institute.timings-info:[CONFIGURE: batch timings]}") String timingsInfo,
            @Value("${institute.demo-class-info:[CONFIGURE: free demo class details]}") String demoClassInfo,
            @Value("${institute.contact-info:[CONFIGURE: institute phone / address]}") String contactInfo) {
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
