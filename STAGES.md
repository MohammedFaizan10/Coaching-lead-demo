# Stages — How This Project Was Built, Step by Step

For Faizan: after each stage you get (1) the goal in simple English,
(2) files created, (3) the most important code, (4) why it is written that way,
(5) one common mistake, and (6) one small exercise. Do the exercise before
moving to the next stage — that is how the skill becomes yours.

---

## Stage 1 — Project setup (pom.xml)

**Goal:** Tell Maven what the project is and which libraries it needs, so one
command can download everything and run the app.

**Files:** `pom.xml`, `LeadDemoApplication.java`, `application.properties`

**Key code:**
```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.3.4</version>
</parent>
<properties><java.version>17</java.version></properties>
<dependencies>
    <dependency>spring-boot-starter-web</dependency>        <!-- REST + Tomcat -->
    <dependency>spring-boot-starter-data-jpa</dependency>   <!-- database -->
    <dependency>spring-boot-starter-validation</dependency> <!-- @NotBlank etc. -->
    <dependency>h2</dependency>                             <!-- demo DB -->
    <dependency>mysql-connector-j</dependency>
    <dependency>postgresql</dependency>
</dependencies>
```
```java
@SpringBootApplication
public class LeadDemoApplication {
    public static void main(String[] args) {
        SpringApplication.run(LeadDemoApplication.class, args);
    }
}
```

**Why:** The parent POM manages compatible versions for you — you never guess
which Hibernate works with which Spring. "Starters" are bundles: `starter-web`
brings Spring MVC + Jackson (JSON) + embedded Tomcat. `@SpringBootApplication`
turns on auto-configuration and scans this package and below for your classes,
which is why all code lives under `com.faizan.leaddemo`.

**Common mistake:** Putting a class outside the main package (e.g.
`com.faizan.other`) — Spring silently won't find it, and you get
"No qualifying bean" errors.

**Exercise:** Remove `starter-validation` temporarily, run the app, and POST a
lead with no phone. What changes? Put it back and compare. (This teaches you
what each starter actually does.)

---

## Stage 2 — Lead entity and enums

**Goal:** Describe one enquiry as a Java class that becomes a database table.

**Files:** `model/Lead.java`, `model/LeadStatus.java`, `model/LeadSource.java`

**Key code:**
```java
@Entity
@Table(name = "leads")
public class Lead {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String studentName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private LeadStatus status = LeadStatus.NEW;

    private LocalDateTime createdAt;
    private LocalDateTime followUpAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
        if (followUpAt == null) followUpAt = createdAt.plusDays(1);
    }
    // getters/setters...
}
```
```java
public enum LeadStatus { NEW, CONTACTED, DEMO_BOOKED, ENROLLED, LOST }
public enum LeadSource { WHATSAPP, WEBSITE, WALKIN }
```

**Why:** Enums stop typos — status can only be one of five values, never
"new" / "New " / "NEWW". `EnumType.STRING` stores readable text in the DB.
`@PrePersist` runs just before INSERT, so *every* creation path (API, webhook,
seed) gets timestamps and a default follow-up — the rule lives in one place.
Defaults in field initialisers (`status = NEW`) mean a new Lead is always in a
valid starting state.

**Common mistake:** Using `EnumType.ORDINAL` (stores 0,1,2...). Reorder the
enum later and old rows silently change meaning.

**Exercise:** Add a `city` field to `Lead` only, restart, and check the H2
console — did the column appear? Why does H2 recreate it but MySQL with
`ddl-auto=update` behave differently?

---

## Stage 3 — Repository

**Goal:** Talk to the database without writing SQL or JDBC boilerplate.

**Files:** `repository/LeadRepository.java`

**Key code:**
```java
public interface LeadRepository extends JpaRepository<Lead, Long> {
    List<Lead> findByStatusOrderByCreatedAtDesc(LeadStatus status);
    long countByStatus(LeadStatus status);
    long countByCreatedAtBetween(LocalDateTime from, LocalDateTime to);
    List<Lead> findByFollowUpAtLessThanEqualAndStatusNotInOrderByFollowUpAtAsc(
            LocalDateTime now, Collection<LeadStatus> excludedStatuses);
}
```

**Why:** `JpaRepository` already gives `save`, `findById`, `findAll`, `delete`,
`count`. For custom queries, Spring Data parses the **method name** into a
query — read it as a sentence: "find by followUpAt <= ? and status not in ?,
order by followUpAt asc". You write an interface; Spring generates the class
at runtime. This is the DAO pattern from your StaffSync project, automated.

**Common mistake:** Naming a method with a property that doesn't exist on the
entity (e.g. `findByCourse` when the field is `courseInterest`) — the app
fails at startup, which is actually good: errors early, not in production.

**Exercise:** Add `findByPhone(String phone)` and
`findByCourseInterestContainingIgnoreCase(String text)`. Restart — if it
boots, your names are valid. Then use one of them in the service.

---

## Stage 4 — DTOs and validation

**Goal:** Define exactly what clients may send and what they receive —
separately from the database entity.

**Files:** `dto/CreateLeadRequest.java`, `dto/LeadResponse.java`,
`dto/StatusUpdateRequest.java`, `dto/WhatsAppWebhookRequest.java`,
`dto/WhatsAppWebhookResponse.java`, `dto/StatsResponse.java`

**Key code:**
```java
public record CreateLeadRequest(
        @NotBlank(message = "studentName is required")
        @Size(max = 120) String studentName,

        @NotBlank(message = "phone is required")
        @Size(max = 20) String phone,

        @Email(message = "email must be valid") String email,
        String courseInterest,
        LeadSource source,
        String message,
        LocalDateTime followUpAt,
        String notes
) {}
```
```java
public record LeadResponse(Long id, String studentName, /* ... */) {
    public static LeadResponse from(Lead lead) { /* copy fields */ }
}
```

**Why:** Notice what is *missing* from the request: no `id`, no `status`, no
`createdAt`. A client physically cannot create an ENROLLED lead or fake a
timestamp — the server decides. Records are immutable and boilerplate-free,
perfect for DTOs. Validation annotations run before your controller code, so
bad input gets a clean HTTP 400 instead of a crash or dirty data.

**Common mistake:** Accepting the entity directly in `@RequestBody Lead lead`.
It "works" in demos, then a client sets `id` and overwrites someone else's
row, or lazy-loaded fields explode during JSON conversion.

**Exercise:** POST `{"studentName":"","phone":"9000000001","email":"not-an-email"}`.
Read the 400 response. Which annotations fired? Now add
`@Pattern(regexp = "[0-9+ -]{10,15}")` on phone and test again.

---

## Stage 5 — Service layer + auto-reply

**Goal:** Put all business rules in one place, so every entry point (REST,
webhook, future mobile app) behaves identically.

**Files:** `service/LeadService.java`, `service/AutoReplyService.java`

**Key code:**
```java
@Service
public class LeadService {
    private final LeadRepository leadRepository;   // constructor injection

    @Transactional
    public LeadResponse createLead(CreateLeadRequest request) {
        Lead lead = new Lead();
        lead.setStudentName(request.studentName().trim());
        lead.setSource(request.source() != null ? request.source() : LeadSource.WEBSITE);
        lead.setStatus(LeadStatus.NEW);            // server decides, always
        // ... copy remaining fields ...
        return LeadResponse.from(leadRepository.save(lead));
    }
}
```
```java
@Service
public class AutoReplyService {
    public AutoReplyService(
            @Value("${institute.name:Demo Coaching Institute, Hyderabad}") String instituteName,
            @Value("${institute.fees-info:[CONFIGURE: course fees]}") String feesInfo, ...) { ... }

    public String buildAutoReply(String studentName, String courseInterest) {
        return """
                Hi %s, thanks for contacting %s!
                You asked about: %s
                Fees: %s ...""".formatted(name, instituteName, course, feesInfo);
    }
}
```

**Why:** Constructor injection makes dependencies explicit and the class easy
to unit-test (see `AutoReplyServiceTest` — no Spring needed). `@Transactional`
means the method's DB work commits or rolls back as one unit. The auto-reply
keeps *structure* in code and *facts* (fees, timings) in
`application.properties` — an institute changing fees should never need a
developer or a recompile. `[CONFIGURE: ...]` placeholders make unfinished
setup impossible to miss.

**Common mistake:** Putting business logic in the controller. Then the webhook
needs the same logic, you copy-paste it, and the two copies drift apart.

**Exercise:** Change `institute.fees-info` in properties, restart, trigger the
webhook, and confirm the reply changed with zero code edits. Then write the
same change as if fees were hard-coded — feel the difference.

---

## Stage 6 — REST controller

**Goal:** Expose the service over HTTP with correct URLs, verbs, and status codes.

**Files:** `controller/LeadController.java`

**Key code:**
```java
@RestController
@RequestMapping("/api/leads")
public class LeadController {

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public LeadResponse createLead(@Valid @RequestBody CreateLeadRequest request) {
        return leadService.createLead(request);
    }

    @GetMapping
    public List<LeadResponse> listLeads(@RequestParam(required = false) LeadStatus status) {
        return leadService.listLeads(status);
    }

    @GetMapping("/stats")                       // declared before /{id}
    public StatsResponse stats() { return leadService.stats(); }

    @PatchMapping("/{id}/status")
    public LeadResponse updateStatus(@PathVariable Long id,
                                     @Valid @RequestBody StatusUpdateRequest request) {
        return leadService.updateStatus(id, request);
    }
}
```

**Why:** Controllers are thin translators: HTTP in → service call → HTTP out.
`@Valid` switches on DTO validation. `@ResponseStatus(CREATED)` returns 201,
the correct code for "a resource was created". `PATCH` (partial update) fits
"change only the status"; `PUT` would imply replacing the whole lead.
Spring converts the `status` query string to the enum automatically — invalid
values get 400 for free.

**Common mistake:** Returning 200 for everything and error messages inside a
"success" JSON. Clients (and interviewers) expect real status codes:
201/200/400/404.

**Exercise:** With curl, create a lead, list with `?status=NEW` and
`?status=ENROLLED`, PATCH it to `DEMO_BOOKED`, and GET a non-existent id.
Note the status code of each response (`curl -i` shows headers).

---

## Stage 7 — WhatsApp webhook (simulated)

**Goal:** Show how an external system (WhatsApp) pushes an enquiry into your
app, triggering lead creation + instant reply + owner alert.

**Files:** `controller/WhatsAppWebhookController.java`,
`dto/WhatsAppWebhookRequest.java`, `dto/WhatsAppWebhookResponse.java`

**Key code:**
```java
@PostMapping
@ResponseStatus(HttpStatus.CREATED)
public WhatsAppWebhookResponse receiveEnquiry(@Valid @RequestBody WhatsAppWebhookRequest request) {
    LeadResponse lead = leadService.createLead(new CreateLeadRequest(
            name, request.from(), null, request.courseInterest(),
            LeadSource.WHATSAPP, request.message(), null,
            "Created from simulated WhatsApp webhook"));

    return new WhatsAppWebhookResponse(
            lead,
            autoReplyService.buildAutoReply(name, request.courseInterest()),
            autoReplyService.buildOwnerAlert(name, request.from(), request.courseInterest()));
}
```

**Why:** A webhook is reverse-API: WhatsApp calls *your* URL when a message
arrives; you don't poll. Notice the reuse — the webhook builds a normal
`CreateLeadRequest` and calls the same service, so WhatsApp leads get identical
defaults and validation as website leads. **Simulated vs real:** here the reply
text is *returned* in JSON. In production you'd call the WhatsApp Business
Platform/BSP API to send it, verify the webhook signature, respect opt-in and
the 24-hour window with approved templates, and make handling idempotent
(providers may deliver the same event twice).

**Common mistake:** Building a separate "WhatsApp lead" table/logic path. One
pipeline with a `source` field is simpler and reports stay unified.

**Exercise:** Send the same webhook payload twice. You now have two leads —
design (on paper) how you'd prevent duplicates: which fields, what time
window, unique constraint or check-before-insert? Then implement the check.

---

## Stage 8 — Stats and follow-ups

**Goal:** Answer the owner's morning questions: how many leads, how many today,
who must be called now?

**Files:** `service/LeadService.java` (`stats()`), `dto/StatsResponse.java`,
repository count/follow-up queries

**Key code:**
```java
Map<LeadStatus, Long> byStatus = new EnumMap<>(LeadStatus.class);
for (LeadStatus status : LeadStatus.values()) {
    byStatus.put(status, leadRepository.countByStatus(status));
}

long todayLeads = leadRepository.countByCreatedAtBetween(
        today.atStartOfDay(), today.plusDays(1).atStartOfDay().minusNanos(1));

List<LeadResponse> followUpsDue = leadRepository
        .findByFollowUpAtLessThanEqualAndStatusNotInOrderByFollowUpAtAsc(
                LocalDateTime.now(), List.of(LeadStatus.ENROLLED, LeadStatus.LOST))
        .stream().map(LeadResponse::from).toList();
```

**Why:** Every status appears in the map even when zero — dashboards shouldn't
have missing cards. "Today" is a range query on `createdAt`, not string
matching. Follow-ups due excludes ENROLLED/LOST: finished leads must never
nag the team. Ordering by `followUpAt` ascending puts the most overdue first.

**Common mistake:** Loading all leads into Java and counting with loops. Fine
for 6 demo rows, painful for 60,000. Let the database count — that's its job.

**Exercise:** Add `conversionRate` (ENROLLED ÷ total) to `StatsResponse`.
Handle total = 0 without dividing by zero. Add a test assertion for it.

---

## Stage 9 — Dashboard (static HTML + fetch)

**Goal:** A one-page UI the institute team can actually use, calling the same
API as curl does.

**Files:** `src/main/resources/static/index.html`

**Key code:**
```js
async function refresh() {
  const [stats, leads] = await Promise.all([
    fetch("/api/leads/stats").then(r => r.json()),
    fetch("/api/leads" + (filter ? "?status=" + filter : "")).then(r => r.json())
  ]);
  // render stats cards, follow-ups list, lead table...
}

async function updateStatus(id, status) {
  await fetch(`/api/leads/${id}/status`, {
    method: "PATCH",
    headers: {"Content-Type": "application/json"},
    body: JSON.stringify({status})
  });
  refresh();
}
```

**Why:** Spring Boot serves `static/index.html` at `/` automatically — no
separate frontend server for the demo. The dashboard is just another API
client; if the API is well designed, any UI (this page, React later, a mobile
app) can sit on top. All user text is escaped (`esc()`) before inserting into
HTML — a student named `<script>...` must never execute in the owner's browser
(XSS). Relative URLs (`/api/...`) keep it working on any host/port.

**Common mistake:** Opening `index.html` as a file (`file://...`) and wondering
why fetch fails. It must be served by the app at `http://localhost:8080`.

**Exercise:** Add a search box that filters the table by phone number in
JavaScript. Then think: when would you move that filtering to the backend
instead? (Hint: thousands of leads.)

---

## Stage 10 — Tests, Docker, README

**Goal:** Prove it works, package it so it runs anywhere, and document it so a
client (or future you) can run it without help.

**Files:** `src/test/java/com/faizan/leaddemo/LeadApiTest.java`,
`AutoReplyServiceTest.java`, `Dockerfile`, `docker-compose.yml`, `README.md`

**Key code:**
```java
@SpringBootTest
@AutoConfigureMockMvc
class LeadApiTest {
    @Autowired MockMvc mockMvc;

    @Test
    void whatsappWebhook_createsLeadAndReturnsAutoReply() throws Exception {
        mockMvc.perform(post("/api/webhooks/whatsapp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"from":"9000000014","name":"Demo Student Z",
                             "message":"Hi, NEET fees?","courseInterest":"NEET Long Term"}"""))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lead.source").value("WHATSAPP"))
                .andExpect(jsonPath("$.suggestedAutoReply", containsString("NEET Long Term")));
    }
}
```
```dockerfile
FROM maven:3.9-eclipse-temurin-17 AS build   # stage 1: build the jar
WORKDIR /app
COPY pom.xml .
RUN mvn -q dependency:go-offline             # cache dependencies layer
COPY src ./src
RUN mvn -q clean package -DskipTests

FROM eclipse-temurin:17-jre                  # stage 2: run only
COPY --from=build /app/target/coaching-lead-demo-0.1.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
```

**Why:** MockMvc tests the full HTTP → controller → service → database path
without a real server; the auto-reply test is a plain unit test (no Spring)
because that class has no framework dependencies. Tests are what let you change
code for a client without fear. The multi-stage Dockerfile keeps Maven and
source code out of the final image (smaller, safer), and copying `pom.xml`
before `src` lets Docker cache the dependency layer. Compose adds MySQL with a
healthcheck so the app doesn't crash racing the database, and a volume so data
survives restarts. README + demo script turn code into something sellable.

**Common mistake:** Writing tests only for the happy path. The validation-failure
test and the follow-up-due stats test are the ones that catch real regressions.

**Exercise:** Break something on purpose (e.g. change default status to
CONTACTED), run `mvn test`, read the failure, fix it. Then run
`docker compose up --build`, add a lead, restart the containers, and confirm
the lead is still there — then explain why H2 lost it but MySQL didn't.

---

## How to use these stages with Muse

Ask stage by stage: "Explain Stage 4 again with an example", "Check my
exercise answer", or "Give me a harder exercise for Stage 7". Bring your
attempt first — struggling a little, then getting feedback, is how this
becomes permanent skill instead of copied code.
