# Learning Guide — Coaching Institute Lead Response System

Written for Faizan: Java/Spring Boot trainee who already knows REST basics,
JPA/Hibernate, MySQL/PostgreSQL, and Docker/AWS basics. Goal: understand this
project deeply enough to (a) explain it to a client, (b) answer interview
questions about it, and (c) reuse the same patterns in future projects.

**Honesty note first:** the WhatsApp part is *simulated*. No real WhatsApp
message is sent or received. What is real: the Spring Boot API, database,
dashboard, validation, tests, and Docker setup. Section 8 explains what a real
WhatsApp integration adds.

---

## 1. The problem and user flow (plain English)

A coaching institute gets enquiries from WhatsApp, its website, and walk-ins.
Three things go wrong:

1. **Slow first reply.** A student messages at 9 PM, gets a reply next morning,
   and has already asked two other institutes.
2. **Scattered records.** Enquiries sit in personal chats, notebooks, and Excel
   sheets. Nobody knows who was called.
3. **Forgotten follow-ups.** "Call me next week" depends on someone's memory.

This system fixes the process, not the selling:

```
Student sends enquiry (WhatsApp / website / walk-in)
        │
        ▼
System instantly replies with fees, timings, demo-class info   ← auto-reply
        │
        ▼
Lead is saved as NEW + owner gets a "new lead" alert
        │
        ▼
Counsellor calls → status CONTACTED → DEMO_BOOKED → ENROLLED (or LOST)
        │
        ▼
Every morning, dashboard shows "Follow-ups due" so nobody is forgotten
```

The key idea you can reuse everywhere: **capture → instant response → tracked
pipeline → scheduled follow-up → simple stats.** Clinics, real-estate agents,
salons, and repair shops all have the same shape; only the words change.

---

## 2. Architecture, layer by layer

This is the standard Spring Boot layered architecture you will see in almost
every backend job. Each layer has one job:

| Layer | Folder | Job | Rule |
|---|---|---|---|
| Controller | `controller/` | Accept HTTP, validate input shape, return HTTP + JSON | No business logic here |
| Service | `service/` | Business rules (defaults, pipeline logic, stats) | Controllers call services, never repositories directly (in this project) |
| Repository | `repository/` | Database access via Spring Data JPA | Interface only; Spring generates the implementation |
| Entity | `model/` | Java class mapped to a database table | Never expose entities directly in the API |
| DTO | `dto/` | Request/response shapes for the API | Protects your database design from API changes |
| Config | `config/` | Startup beans (seed data) | Runs once at boot |
| Static dashboard | `resources/static/index.html` | Browser UI that calls the API with `fetch()` | Just another API client, like curl or Postman |

### Request lifecycle: `POST /api/leads`

1. Browser/curl sends JSON: `{"studentName":"...","phone":"...","source":"WEBSITE"}`.
2. **Tomcat** (embedded in Spring Boot) receives it; Spring MVC matches the URL
   and method to `LeadController.createLead()`.
3. **Jackson** converts JSON → `CreateLeadRequest` record. The string `"WEBSITE"`
   becomes the enum `LeadSource.WEBSITE`; an invalid value fails here with 400.
4. `@Valid` triggers **Bean Validation**: `@NotBlank` on name/phone, `@Email`
   format, `@Size` limits. Failure → HTTP 400, controller body never runs.
5. Controller calls `leadService.createLead(request)` — one line. Thin controller.
6. **Service** applies business rules: trims strings, defaults source to WEBSITE
   if missing, forces status NEW (clients cannot create an "ENROLLED" lead).
7. Service builds a `Lead` **entity** and calls `leadRepository.save(lead)`.
8. **Spring Data JPA / Hibernate** generates `INSERT INTO leads ...`. Before the
   insert, `@PrePersist` on the entity sets `createdAt = now` and defaults
   `followUpAt = tomorrow`.
9. The saved entity (now with generated `id`) is converted to `LeadResponse`
   DTO — the entity itself never leaves the service layer.
10. Jackson converts the DTO → JSON; `@ResponseStatus(CREATED)` makes it HTTP 201.

### Request lifecycle: WhatsApp webhook `POST /api/webhooks/whatsapp`

1. Payload arrives: `{"from":"9000000008","name":"...","message":"...","courseInterest":"..."}`.
   In production this HTTP call would come from Meta/BSP servers, not a human.
2. `WhatsAppWebhookController` validates it, then **reuses** `LeadService.createLead()`
   with `source = WHATSAPP` — same pipeline, no duplicated logic. This is the
   whole point of the service layer.
3. `AutoReplyService.buildAutoReply()` fills the template with institute details
   from `application.properties`.
4. `buildOwnerAlert()` creates the "New lead: ..." summary.
5. Response JSON contains the lead, `suggestedAutoReply`, and `ownerAlert`.
   **Simulated part:** in production, code here would call the WhatsApp API to
   actually send the reply and push the alert. The demo returns the texts so you
   can see exactly what *would* be sent.

---

## 3. Key concepts, explained simply

### REST
Resources (leads) identified by URLs; HTTP verbs say what to do:
`POST` create, `GET` read, `PATCH` partial update. Status codes communicate
results: 201 created, 200 ok, 400 bad input, 404 not found. Stateless: each
request carries everything needed; the server keeps no session for the API.

### DTO vs Entity
Entity = database truth (has JPA annotations, internal fields, relationships).
DTO = API contract (only what clients send/receive). If you expose entities:
clients could set `id`/`status`/`createdAt` themselves, lazy-loading can crash
JSON serialization, and every table change breaks your API. Here,
`CreateLeadRequest` has no `status` field at all — the service decides it.
Records (`public record CreateLeadRequest(...)`) are perfect DTOs: immutable,
no boilerplate.

### JPA, enums, and relationships
- `@Entity` + `@Table` map `Lead` → `leads` table; `@Id @GeneratedValue(IDENTITY)`
  lets the database generate ids.
- `@Enumerated(EnumType.STRING)` stores `NEW`, `CONTACTED` as readable text.
  Always prefer STRING over ORDINAL (numbers break when you reorder the enum).
- This project has **one** entity, so no relationships yet. The natural next
  step: a `Counsellor` entity with `@ManyToOne` from Lead (many leads → one
  counsellor), and a `FollowUpNote` entity with `@OneToMany` from Lead.
  Remember: the side with the foreign key column is the owning side; use
  `FetchType.LAZY` by default and fetch explicitly when needed.

### Validation
Two lines of defence: Bean Validation on DTOs (`@NotBlank`, `@Email`, `@Size`)
for friendly 400 errors, and `@Column(nullable = false)` in the database as the
last guard. Validate at the edge, enforce in the database.

### Transactions
`@Transactional` on service methods = all database changes in that method commit
together or roll back together. `@Transactional(readOnly = true)` for reads
tells Hibernate to skip dirty-checking (faster, safer). Put transactions on the
service layer, because one business operation may touch several repositories.

### Status workflow (state machine)
`NEW → CONTACTED → DEMO_BOOKED → ENROLLED / LOST`. The status is not just a
label: `LeadService.updateStatus()` adds behaviour — moving to CONTACTED or
DEMO_BOOKED auto-schedules the next follow-up in 2 days unless one is given.
Future improvement: reject illegal jumps (e.g. LOST → ENROLLED) explicitly.

### Webhook
A webhook is "reverse API": instead of you polling WhatsApp every minute asking
"any new messages?", WhatsApp calls *your* URL when a message arrives. Your
endpoint must respond fast (200/201), verify the sender (signature check in
production), and be idempotent (the same event may be delivered twice).

### Auto-reply templates
`AutoReplyService` is a template + configuration: text structure in code,
institute facts in `application.properties` via `@Value`. Changing fees should
never require recompiling. The `[CONFIGURE: ...]` placeholders are deliberate —
never send placeholder text to a real student.

### Stats queries
`LeadRepository` shows Spring Data's derived query methods: the method *name*
becomes the query (`countByStatus`, `countByCreatedAtBetween`,
`findByFollowUpAtLessThanEqualAndStatusNotInOrderByFollowUpAtAsc`). No SQL
written, but you must be able to read the name as a sentence. For complex
reports you'd switch to `@Query` JPQL or native SQL.

### H2 vs MySQL/PostgreSQL
H2 = in-memory, zero setup, data gone on restart (`create-drop`). Perfect for
demos and tests; useless for real data. MySQL/PostgreSQL = persistent,
multi-user, production. Spring profiles switch between them:
`application.properties` (H2), `application-mysql.properties`,
`application-postgres.properties`, activated with
`--spring.profiles.active=mysql`. Same code, different config — that is the
power of JPA + externalised configuration. Credentials come from environment
variables, never hard-coded.

### Docker
`Dockerfile` is multi-stage: stage 1 (Maven + JDK) builds the jar, stage 2
(JRE only) runs it — smaller, safer image. `docker-compose.yml` runs app +
MySQL together, wires them by service name (`DB_HOST: db`), persists data in a
volume, and waits for MySQL's healthcheck before starting the app. This is the
same pattern you'd deploy on AWS EC2.

---

## 4. File-by-file map

```
pom.xml                        Maven build: Spring Web, Data JPA, Validation,
                               H2 + MySQL + PostgreSQL drivers, tests. Java 17.
Dockerfile                     Multi-stage build → slim runtime image.
docker-compose.yml             App + MySQL 8.4, healthcheck, volume.
README.md                      Run instructions, curl examples, demo script.
CLIENT-DEMO-SUMMARY.md         One-page client-facing pilot offer.
LEARNING_GUIDE.md              This file.

src/main/java/com/faizan/leaddemo/
  LeadDemoApplication.java     @SpringBootApplication entry point. Component
                               scanning starts from this package downwards.
  model/Lead.java              Entity: fields, enums, @PrePersist defaults.
  model/LeadStatus.java        NEW, CONTACTED, DEMO_BOOKED, ENROLLED, LOST.
  model/LeadSource.java        WHATSAPP, WEBSITE, WALKIN.
  repository/LeadRepository.java  JpaRepository + derived query methods.
  dto/CreateLeadRequest.java   Incoming enquiry + validation rules.
  dto/LeadResponse.java        Outgoing lead shape + from(entity) mapper.
  dto/StatusUpdateRequest.java PATCH body: status, optional followUpAt/notes.
  dto/WhatsAppWebhookRequest.java / WhatsAppWebhookResponse.java
  dto/StatsResponse.java       Totals, by-status map, today, follow-ups due.
  service/LeadService.java     Business rules: create, list, status, stats.
  service/AutoReplyService.java  Auto-reply + owner-alert text templates.
  controller/LeadController.java          /api/leads endpoints.
  controller/WhatsAppWebhookController.java  Simulated webhook endpoint.
  config/SeedData.java         Fictional demo leads, only if table is empty.

src/main/resources/
  application.properties       H2 demo config + institute auto-reply text.
  application-mysql.properties / application-postgres.properties
  static/index.html            Dashboard: stats cards, follow-ups, lead table
                               with status filter, add-lead form, WhatsApp
                               simulator. Vanilla JS fetch() calls.

src/test/java/com/faizan/leaddemo/
  LeadApiTest.java             MockMvc integration tests: create/list/filter,
                               validation failure, status update, stats,
                               webhook end-to-end.
  AutoReplyServiceTest.java    Plain unit tests for template building.
```

---

## 5. Five-day study plan (~2 hours/day)

**Day 1 — Run it and poke it.**
Run `mvn spring-boot:run`, open the dashboard, add leads, change statuses,
run the WhatsApp simulator. Then repeat everything with curl from the README.
Exercise: create a lead with missing phone (see the 400), with `"source":"EMAIL"`
(invalid enum), and fetch `/api/leads/9999` (404). Write down what each error
looks like — clients and interviewers love this.

**Day 2 — Read the request path.**
Trace `POST /api/leads` through controller → DTO → service → repository →
entity, with the code open. Exercise: add a `city` field end-to-end (entity,
DTOs, seed data, dashboard column). This one exercise teaches the whole stack.

**Day 3 — Database and JPA.**
Open the H2 console, run `SELECT * FROM leads`. Read `LeadRepository` method
names aloud as sentences. Exercise: add `findByCourseInterestContainingIgnoreCase`
and a `GET /api/leads?course=` filter. Then switch to MySQL via Docker Compose
and confirm data survives a restart (H2 data does not — understand why).

**Day 4 — Business logic and tests.**
Read `LeadService.updateStatus()` and `stats()`. Exercise: reject illegal
status jumps (ENROLLED/LOST are final) with a clear error, and write a test
for it in `LeadApiTest`. Run `mvn test` after every change — green tests are
your safety net for client work.

**Day 5 — Make it yours.**
Change institute name/fees/timings in properties; restyle the dashboard colours;
add one feature you choose: counsellor assignment, search by phone, CSV export,
or a daily follow-up digest endpoint. Finish by recording yourself doing the
2-minute demo script from the README — if you can explain it smoothly, you
understand it.

Small modifications to try anytime: new course-specific auto-replies, a
`GET /api/leads/follow-ups` endpoint, pagination on the lead list
(`Pageable`), sorting, and `@ControllerAdvice` for clean error JSON.

---

## 6. Interview / client-call questions (with model answers)

1. **Walk me through your project.** — "It's a lead-response system for coaching
   institutes. Enquiries from WhatsApp, website, or walk-ins become leads in a
   Spring Boot REST API; the student gets an instant auto-reply, the owner gets
   an alert, and counsellors track NEW → CONTACTED → DEMO_BOOKED → ENROLLED on
   a dashboard with follow-ups due."
2. **Why DTOs instead of exposing entities?** — "Entities are my database
   design; DTOs are the API contract. It stops clients setting fields like
   status or id, avoids lazy-loading serialization issues, and lets me change
   tables without breaking clients."
3. **How does the WhatsApp part work?** — Honest answer: "In the demo it's a
   simulated webhook — same HTTP shape, returns the auto-reply text. Production
   connects the WhatsApp Business Platform or a BSP, adds signature
   verification, opt-in, and approved templates, then sends the reply through
   their API. The lead pipeline behind it doesn't change."
4. **What is a webhook?** — "The provider calls my URL when an event happens,
   instead of me polling. It must respond fast, verify the sender, and handle
   duplicate deliveries."
5. **H2 vs MySQL?** — "H2 in-memory for zero-setup demo/tests; MySQL or
   PostgreSQL via Spring profiles for production persistence. Same JPA code."
6. **How do you handle validation?** — "Bean Validation on DTOs for 400s with
   messages, plus database constraints as the last guard."
7. **Where are transactions and why?** — "On service methods, because one
   business operation should commit or roll back as a unit; read-only for
   queries."
8. **How are stats computed?** — "Derived repository queries: count by status,
   created-between for today, followUpAt <= now excluding ENROLLED/LOST for
   follow-ups due."
9. **How would you add counsellor assignment?** — "A Counsellor entity,
   `@ManyToOne` from Lead, assignment endpoint, and filter leads by counsellor.
   Plus Spring Security roles so counsellors see only their leads."
10. **How do you prevent duplicate leads?** — "Check by phone + course within a
    time window before insert, or a unique constraint with graceful handling;
    webhooks also need idempotency keys."
11. **How is it deployed?** — "Multi-stage Dockerfile, Compose with MySQL and a
    healthcheck locally; on AWS EC2 the same containers behind HTTPS, secrets
    via environment variables."
12. **How do you test it?** — "MockMvc integration tests for the API flows and
    unit tests for the auto-reply template; `mvn test` must stay green."
13. **What if 1,000 enquiries arrive in an hour?** — "The API is stateless, so
    run multiple instances behind a load balancer; database indexes on status,
    phone, followUpAt; move alerts to a queue so webhooks return instantly."
14. **Client: "Will this guarantee more admissions?"** — "No honest system can
    guarantee admissions. What it guarantees is instant first reply and zero
    forgotten follow-ups — you can measure response time and follow-up
    completion yourself during the pilot."
15. **Client: "What do you need from us?"** — "Course/fees/timings text, the
    enquiry number, one person to use the dashboard daily, and 30 minutes for
    training. I handle the technical setup."

---

## 7. Common errors and debugging checklist

| Symptom | Likely cause | Fix |
|---|---|---|
| `Port 8080 was already in use` | Another app running | Stop it, or `server.port=8081` / `--server.port=8081` |
| 400 on POST with field errors | Validation failed | Read the response body; check `@NotBlank` fields and enum spelling (`WHATSAPP`, not `WhatsApp`) |
| 400 "Failed to convert" for status filter | Invalid enum in query param | Use exact `NEW/CONTACTED/...` |
| 404 on `/api/leads/stats` confusion | Route ordering | `/stats` is declared before `/{id}` in the controller — keep it that way |
| Data disappears on restart | H2 in-memory + `create-drop` | Expected in demo; use MySQL profile/Compose for persistence |
| `Table "LEADS" not found` in H2 console | Wrong JDBC URL | Use `jdbc:h2:mem:leaddemo`, user `sa`, empty password |
| MySQL connection refused in Compose | DB not ready / wrong host | `DB_HOST` must be the service name `db`, not `localhost`; check healthcheck |
| Auto-reply shows `[CONFIGURE: ...]` | Placeholders not replaced | Edit `institute.*` in `application.properties`, restart |
| Dashboard empty but API works | JS error / wrong origin | Open browser console; dashboard must be served from the same app (localhost:8080), not opened as a file |
| Tests fail after your change | You changed behaviour | Read the assertion, decide if code or test is wrong — never delete a test just to go green |

Debugging habit: reproduce with curl → read the full stack trace's first
"Caused by" → check which layer threw it → fix in that layer → add/adjust a test.

---

## 8. Extending it, and what to learn next

**Same skeleton, new niche** (rename fields, keep the pipeline):

- **Clinic:** patient enquiry → appointment auto-reply (doctor timings, fees) →
  NEW → CONFIRMED → VISITED / NO_SHOW, follow-up = reminder before visit.
- **Real estate:** property enquiry → brochure/price auto-reply → NEW →
  SITE_VISIT_BOOKED → NEGOTIATION → CLOSED / LOST.
- **Salon/repair/tuition:** booking enquiry → slot confirmation → reminder →
  completed → review request.

What changes per niche: entity field names, status list, auto-reply template,
dashboard labels. What never changes: capture, instant reply, pipeline,
follow-ups, stats. That reusability is your freelance product.

**Real WhatsApp integration (production checklist):** WhatsApp Business
Platform account or BSP (Twilio/Interakt/Wati), verified business number,
opt-in from students, pre-approved message templates for outside the 24-hour
window, webhook signature verification, idempotency, and per-message costs
paid by the client. Never use unofficial WhatsApp automation — numbers get
banned.

**Learn next, in order:** Spring Security + JWT roles (you already know the
basics — apply them here), pagination/sorting, `@ControllerAdvice` error
handling, Flyway database migrations, scheduled jobs (`@Scheduled` daily
follow-up digest), email/WhatsApp sending via a provider API, basic frontend
(React) only after backend depth, and AWS deployment with HTTPS + backups.

**Final advice:** you do not need to memorise this guide. Rebuild one feature
at a time from the Day 1–5 exercises, keep tests green, and practise explaining
the 2-minute demo out loud. Understanding you can demonstrate beats features
you cannot explain.
