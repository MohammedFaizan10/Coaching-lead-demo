package com.faizan.leaddemo;

import com.faizan.leaddemo.service.AutoReplyService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoReplyServiceTest {

    private final AutoReplyService service = new AutoReplyService(
            "Demo Coaching Institute, Hyderabad",
            "[CONFIGURE: fees]",
            "[CONFIGURE: timings]",
            "[CONFIGURE: demo class]",
            "[CONFIGURE: contact]"
    );

    @Test
    void autoReply_includesNameCourseAndConfigurablePlaceholders() {
        String reply = service.buildAutoReply("Demo Student A", "IIT-JEE Foundation");
        assertTrue(reply.contains("Hi Demo"));
        assertTrue(reply.contains("IIT-JEE Foundation"));
        assertTrue(reply.contains("[CONFIGURE: fees]"));
        assertTrue(reply.contains("Demo Coaching Institute, Hyderabad"));
    }

    @Test
    void autoReply_handlesMissingNameAndCourse() {
        String reply = service.buildAutoReply(null, null);
        assertTrue(reply.contains("Hi there"));
        assertTrue(reply.contains("our courses"));
    }

    @Test
    void ownerAlert_summarisesLead() {
        String alert = service.buildOwnerAlert("Demo Student B", "9000000002", "CA Foundation");
        assertTrue(alert.contains("Demo Student B"));
        assertTrue(alert.contains("CA Foundation"));
    }
}
