# Coaching Institute Lead Response System — Demo

A working demo built by **Mohammed Faizan Ahmed** (Java / Spring Boot) showing how a
coaching institute can capture every enquiry, reply instantly, and never lose a
follow-up.

> Demo data only: "Demo Coaching Institute, Hyderabad" and all students are fictional.
> No real WhatsApp message is sent by this demo — the webhook is simulated.

## What it does

1. **Enquiry capture** — WhatsApp (simulated webhook), website form, or walk-in entry
   all create a lead in one place.
2. **Instant auto-reply** — the student immediately gets fees / timings / demo-class
   info (configurable text), instead of waiting hours for a counsellor.
3. **Owner alert** — the institute gets a "new lead" alert summary.
4. **Pipeline tracking** — NEW → CONTACTED → DEMO_BOOKED → ENROLLED / LOST.
5. **Follow-ups due** — the dashboard surfaces every lead whose follow-up time has
   passed, so no enquiry silently dies.
6. **Stats** — total leads, today's leads, counts by status, follow-ups due.

## Architecture

```
Student (WhatsApp / website / walk-in)
        |
        v
POST /api/webhooks/whatsapp      POST /api/leads
        |                                |
        +-----------> LeadService <------+
                          |
                   LeadRepository (Spring Data JPA)
                          |
              H2 (demo) / MySQL / PostgreSQL
                          |
        GET /api/leads, /api/leads/stats  --->  Dashboard (static/index.html)
        PATCH /api/leads/{id}/status
```

Stack: Java 17, Spring Boot 3.3, Spring Web, Spring Data JPA, Bean Validation,
H2 for the zero-setup demo, MySQL/PostgreSQL profiles for production, Docker.

## Run it

### Option A — Maven (fastest, H2 demo database)

Requires JDK 17+ and Maven 3.9+.

```bash
cd coaching-lead-demo
mvn spring-boot:run
```

Open http://localhost:8080 — dashboard with seeded demo leads.
H2 console (optional): http://localhost:8080/h2-console
(JDBC URL `jdbc:h2:mem:leaddemo`, user `sa`, empty password).

### Option B — Docker Compose (app + MySQL)

```bash
cd coaching-lead-demo
docker compose up --build
```

Open http://localhost:8080. Data persists in the `lead-db-data` volume.

### Option C — MySQL / PostgreSQL profile on your laptop

```bash
# MySQL (create database/user first, or let the URL create the database)
DB_HOST=localhost DB_NAME=leaddemo DB_USERNAME=leaddemo DB_PASSWORD=leaddemo \
  mvn spring-boot:run -Dspring-boot.run.profiles=mysql

# PostgreSQL
DB_HOST=localhost DB_PORT=5432 DB_NAME=leaddemo DB_USERNAME=leaddemo DB_PASSWORD=leaddemo \
  mvn spring-boot:run -Dspring-boot.run.profiles=postgres
```

### Run the tests

```bash
mvn test
```

## API examples (curl)

Create an enquiry:

```bash
curl -X POST http://localhost:8080/api/leads \
  -H "Content-Type: application/json" \
  -d '{"studentName":"Demo Student G","phone":"9000000007","courseInterest":"NEET Long Term","source":"WEBSITE","message":"Fees and timings please?"}'
```

Simulate a WhatsApp enquiry (creates lead + returns auto-reply and owner alert):

```bash
curl -X POST http://localhost:8080/api/webhooks/whatsapp \
  -H "Content-Type: application/json" \
  -d '{"from":"9000000008","name":"Demo Student H","message":"Hi, JEE dropper batch?","courseInterest":"IIT-JEE Advanced"}'
```

List leads / filter by status:

```bash
curl http://localhost:8080/api/leads
curl "http://localhost:8080/api/leads?status=NEW"
curl http://localhost:8080/api/leads/1
```

Update status:

```bash
curl -X PATCH http://localhost:8080/api/leads/1/status \
  -H "Content-Type: application/json" \
  -d '{"status":"DEMO_BOOKED","notes":"Demo booked for Saturday"}'
```

Stats (counts by status, today's leads, follow-ups due):

```bash
curl http://localhost:8080/api/leads/stats
```

## Configuration

Auto-reply text lives in `src/main/resources/application.properties`:

```properties
institute.name=Demo Coaching Institute, Hyderabad
institute.fees-info=[CONFIGURE: ...]
institute.timings-info=[CONFIGURE: ...]
institute.demo-class-info=[CONFIGURE: ...]
institute.contact-info=[CONFIGURE: ...]
```

Replace every `[CONFIGURE: ...]` placeholder with the institute's real details
before showing a client live replies.

## 2-minute demo script (client call)

1. **Problem (20s):** "When a student messages on WhatsApp at 9 PM, they usually get
   a reply next morning — by then they've asked two other institutes. And enquiries
   in notebooks/Excel get forgotten. This system fixes both."
2. **Instant reply (30s):** On the dashboard, use "Simulate a WhatsApp enquiry".
   Show the auto-reply the student receives in seconds — fees, timings, demo class —
   and the owner alert. Say: "Your counsellor still talks to the student; this just
   makes sure the first reply is instant, even at night."
3. **One pipeline (30s):** Show the lead appearing in the table as NEW. Change its
   status to CONTACTED, then DEMO_BOOKED. Filter by status. "Every enquiry from
   WhatsApp, website and walk-ins lives in one list — nothing in personal chats."
4. **No lost follow-ups (25s):** Point at "Follow-ups due now" and the red card.
   "Every morning your team sees exactly who to call today. This is where admissions
   are usually lost — and recovered."
5. **Pilot offer (15s):** "I set this up for your institute in a 7-day pilot —
   your courses, your fees/timings text, your number. Founding price ₹14,999 for
   the first three institutes. You only need to give me your course details and
   one person who will use the dashboard."

Do not promise guaranteed admissions or revenue — promise faster first response
and zero forgotten follow-ups, which the system demonstrably does.

## Project structure

```
src/main/java/com/faizan/leaddemo/
  LeadDemoApplication.java
  model/       Lead, LeadStatus, LeadSource
  repository/  LeadRepository (Spring Data JPA)
  dto/         request/response records with validation
  service/     LeadService, AutoReplyService
  controller/  LeadController, WhatsAppWebhookController
  config/      SeedData (fictional demo leads)
src/main/resources/
  application.properties            (H2 demo)
  application-mysql.properties      (MySQL profile)
  application-postgres.properties   (PostgreSQL profile)
  static/index.html                 (dashboard)
src/test/java/com/faizan/leaddemo/
  LeadApiTest.java, AutoReplyServiceTest.java
Dockerfile, docker-compose.yml
```

## Next steps toward production

- Connect the real WhatsApp Business Platform (or a BSP) to the webhook, with
  opt-in and approved message templates.
- Owner alerts via WhatsApp/email; daily follow-up digest.
- Login + roles for counsellors; export to Excel/Google Sheets.
- Deploy on AWS EC2 with Docker, MySQL/PostgreSQL, HTTPS and backups.
