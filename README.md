# Coaching Institute Lead Response System — Demo

A working demo built by **Mohammed Faizan Ahmed** (Java / Spring Boot) showing how a
coaching institute can capture every enquiry, reply instantly, and never lose a
follow-up.

> Demo data only: "Demo Coaching Institute, Hyderabad" and all students are fictional.
> Stage 1 simulated the WhatsApp webhook. **Stage 2 adds the real Meta WhatsApp
> Cloud API workflow** (verification, signature check, real auto-reply) — see
> "Real WhatsApp Cloud API (Stage 2)" below and `WHATSAPP_STAGE2.md`.
> Without Meta env vars configured, sends are only logged ("simulated send"),
> so the dashboard simulator keeps working with zero setup.

## What it does

1. **Enquiry capture** — WhatsApp (simulated webhook or real Meta Cloud API),
   website form, or walk-in entry all create a lead in one place.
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
institute.name=Demo Coaching Institute, Hyderabad (Demo)
institute.fees-info=CA Foundation Rs 45,000/year, ... (demo fees)
institute.timings-info=Morning batch 7-11 AM, Evening batch 4-8 PM (demo timings)
institute.demo-class-info=Free 3-day demo class (demo)
institute.contact-info=this WhatsApp number, or visit ... (demo address)
```

These are realistic **demo** values so the auto-reply on your own phone looks
real during Stage 2 testing. Replace every value with the client's real
details before showing a client live replies.

## Real WhatsApp Cloud API (Stage 2)

The same endpoint now speaks real Meta:

- `GET /api/webhooks/whatsapp` — Meta verification handshake
  (`hub.mode` / `hub.verify_token` / `hub.challenge`).
- `POST /api/webhooks/whatsapp` — if the payload has
  `"object": "whatsapp_business_account"` it is treated as a real Meta event:
  `X-Hub-Signature-256` is verified (HMAC-SHA256 with your app secret),
  duplicate message ids are deduped, a lead is created from
  `contacts[].profile.name` + `messages[].text.body`, and the auto-reply is
  sent back through the Cloud API. Delivery/read `statuses` payloads are
  acknowledged (200) and ignored. The old simulated JSON payload still works
  for the dashboard simulator.

### 1. Meta app + free test number (Stage 1, in the browser)

1. https://developers.facebook.com/apps/ → **Create App** →
   use case **Connect with customers through WhatsApp**.
2. Open **WhatsApp → API Setup**. Meta creates a free **test business number**
   for you. Note the **Phone number ID** shown there.
3. Under **To**, add **your personal WhatsApp number** (+91...) and enter the
   code Meta sends you. Your number is the *student/recipient* in testing.
4. **Generate access token** and click **Send message** — you should receive
   the `hello_world` template on your phone. Reply "Hi" to it.
5. Also note your **App Secret**: App Dashboard → App Settings → Basic.

> ⚠️ **Never register your personal number as the API sender.** Once a number
> is registered on the WhatsApp Cloud API it can no longer be used normally
> in the WhatsApp app. For testing, Meta's test number is the sender and your
> personal number is the recipient. For a client, register *their* business
> number (or use a second SIM for your own demo).

### 2. Set environment variables (never hard-code secrets)

Windows PowerShell (same window you will run Maven in):

```powershell
$env:WHATSAPP_VERIFY_TOKEN = "faizan-demo-verify"
$env:WHATSAPP_ACCESS_TOKEN = "paste-temporary-token-from-api-setup"
$env:WHATSAPP_PHONE_NUMBER_ID = "paste-phone-number-id"
$env:WHATSAPP_APP_SECRET = "paste-app-secret"
# optional: $env:WHATSAPP_API_VERSION = "v23.0"
mvn spring-boot:run
```

Bash / macOS / Linux:

```bash
export WHATSAPP_VERIFY_TOKEN="faizan-demo-verify"
export WHATSAPP_ACCESS_TOKEN="paste-temporary-token-from-api-setup"
export WHATSAPP_PHONE_NUMBER_ID="paste-phone-number-id"
export WHATSAPP_APP_SECRET="paste-app-secret"
# optional: export WHATSAPP_API_VERSION="v23.0"
mvn spring-boot:run
```

`WHATSAPP_VERIFY_TOKEN` is any string you invent — the same string goes into
Meta's dashboard in step 4. If the access token / phone-number-id are empty,
the app still runs and only logs `[WhatsApp simulated send]`.

### 3. Expose your laptop with a tunnel

Meta must reach your webhook over public HTTPS. With ngrok
(https://ngrok.com/download), in a second terminal:

```bash
ngrok http 8080
```

Copy the `https://....ngrok-free.app` URL it prints.

### 4. Point Meta's webhook at your app

In the App Dashboard: **WhatsApp → Configuration → Webhook → Edit**:

- **Callback URL:** `https://<your-ngrok-host>/api/webhooks/whatsapp`
- **Verify token:** the same value as `WHATSAPP_VERIFY_TOKEN`
  (default `faizan-demo-verify`)

Click **Verify and save** — Meta calls our `GET` endpoint and we echo the
challenge. Then click **Manage** next to Webhook fields and subscribe to the
**`messages`** field.

### 5. Test the real flow

1. From your personal phone, send a WhatsApp message **to Meta's test number**:
   `Hi, I want CA Foundation fees please`
2. Within seconds you should get the auto-reply (demo fees/timings/demo class)
   back on WhatsApp.
3. Open http://localhost:8080 — a new lead with your WhatsApp profile name,
   your number, course "CA Foundation", status NEW, follow-up tomorrow.
4. Watch the app console: `[WhatsApp webhook] lead #... created ...` and
   `[Owner alert] New lead: ...`.

### Rules and pricing you must know

- **24-hour window:** a business can send free-form text only within 24 hours
  of the customer's last message. Outside that window, only pre-approved
  **template** messages are allowed. Our auto-reply is always inside the
  window because the student messages first.
- **Pricing (India, Meta list rates):** service replies (like our auto-reply)
  are free for the first **1,000 per business number per month**, then
  **₹0.115** per delivered message. Marketing template messages cost
  **₹0.8631** each. The client pays Meta/provider charges directly.
- **Temporary token expires** (about a day). Next step for production: create
  a **system user** in Meta Business Settings and generate a permanent token
  with `whatsapp_business_messaging` + `whatsapp_business_management`
  permissions. See `WHATSAPP_STAGE2.md` for teaching notes and common errors.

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
  service/     LeadService, AutoReplyService,
               WhatsAppCloudApiClient (sends via Meta Cloud API),
               WhatsAppSignatureVerifier (X-Hub-Signature-256 HMAC check)
  controller/  LeadController,
               WhatsAppWebhookController (simulated + real Meta webhook)
  config/      SeedData (fictional demo leads)
src/main/resources/
  application.properties            (H2 demo)
  application-mysql.properties      (MySQL profile)
  application-postgres.properties   (PostgreSQL profile)
  static/index.html                 (dashboard)
src/test/java/com/faizan/leaddemo/
  LeadApiTest.java, AutoReplyServiceTest.java, WhatsAppWebhookTest.java
WHATSAPP_STAGE2.md   Stage 2 teaching notes (verification, signature,
                     idempotency, 24-hour window, common errors)
Dockerfile, docker-compose.yml
```

## Next steps toward production

- ✅ Real WhatsApp Cloud API webhook + auto-reply (Stage 2). Still to do for
  production: permanent system-user token, approved templates for
  outside-24-hour messages, opt-in handling, client's own business number.
- Owner alerts via WhatsApp/email; daily follow-up digest.
- Login + roles for counsellors; export to Excel/Google Sheets.
- Deploy on AWS EC2 with Docker, MySQL/PostgreSQL, HTTPS and backups.
