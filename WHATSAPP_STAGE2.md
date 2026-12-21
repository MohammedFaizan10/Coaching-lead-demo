# Stage 2 Teaching Notes — Real WhatsApp Cloud API

Faizan, Stage 1 was a *simulation*: our dashboard pretended to be WhatsApp.
Stage 2 is the **real workflow**: a student messages a real WhatsApp business
number, Meta calls our Spring Boot app, we save the lead, and the auto-reply
goes back to the student's phone through Meta's Cloud API.

```
Student's phone                Meta servers                 Your Spring Boot app
      |                              |                               |
      |  "Hi, CA Foundation fees?"   |                               |
      |----------------------------->|  POST /api/webhooks/whatsapp  |
      |                              |------------------------------>|
      |                              |        verify signature       |
      |                              |        dedupe message id      |
      |                              |        create lead in DB      |
      |                              |  POST graph.facebook.com/.../messages
      |                              |<------------------------------|
      |  auto-reply (fees, timings)  |                               |
      |<-----------------------------|                               |
```

## What changed in the code

| File | Change |
|---|---|
| `controller/WhatsAppWebhookController.java` | Rewritten: `GET` verification handshake + `POST` that handles **both** real Meta payloads and the old simulated JSON |
| `service/WhatsAppCloudApiClient.java` | **New.** Sends text via `POST https://graph.facebook.com/{version}/{phone-number-id}/messages`. If env vars are missing it only logs a "simulated send" |
| `service/WhatsAppSignatureVerifier.java` | **New.** Verifies `X-Hub-Signature-256` (HMAC-SHA256) |
| `service/AutoReplyService.java` | Defaults are now realistic demo values instead of `[CONFIGURE: ...]` |
| `application.properties` | Realistic demo institute values + `whatsapp.*` config from env vars |
| `WhatsAppWebhookTest.java` | **New tests:** verification OK/fail, real payload → lead, duplicate dedupe, statuses ignored, bad signature → 403, interactive reply, signature unit test |

The dashboard simulator still works exactly like Stage 1 — same endpoint,
simulated JSON in, `201` + lead + suggested auto-reply + owner alert out.

## Concept 1 — Webhook verification (the GET handshake)

When you save the callback URL in Meta's dashboard, Meta first asks
"is this really your server?" It sends:

```
GET /api/webhooks/whatsapp?hub.mode=subscribe
    &hub.verify_token=faizan-demo-verify
    &hub.challenge=1234567890
```

Our code checks `hub.verify_token` equals our `WHATSAPP_VERIFY_TOKEN` and
echoes `hub.challenge` back as **plain text**. Match → Meta saves the webhook.
Mismatch → we answer `403` and Meta refuses. The verify token is just a shared
password you invent; it must be identical in both places.

```java
@GetMapping
public ResponseEntity<String> verifyWebhook(
        @RequestParam(name = "hub.mode", required = false) String mode,
        @RequestParam(name = "hub.verify_token", required = false) String token,
        @RequestParam(name = "hub.challenge", required = false) String challenge) {

    if ("subscribe".equals(mode) && verifyToken.equals(token) && challenge != null) {
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(challenge);
    }
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body("Verification failed");
}
```

## Concept 2 — Signature verification (is this really Meta?)

Anyone who finds your webhook URL could POST fake "student" messages.
So Meta signs every POST: `X-Hub-Signature-256: sha256=<HMAC-SHA256 of the
raw body, keyed with your App Secret>`. Only Meta and you know the secret,
so if our recomputed HMAC matches, the request is genuine.

Two details that matter:

1. **Raw body.** The HMAC is over the exact bytes received. That is why the
   controller takes `@RequestBody byte[] rawBody` and parses JSON itself with
   Jackson — if Spring parsed and re-serialised the JSON, the bytes would
   change and every signature would fail.
2. **Constant-time compare** (`MessageDigest.isEqual`) so attackers can't
   guess the signature byte-by-byte using response timing.

If `WHATSAPP_APP_SECRET` is not set, we log a warning and accept (local test
only). In production the secret must always be set.

## Concept 3 — Parsing Meta's payload

Real payloads are deeply nested. The parts we use:

```
entry[]                       one per WhatsApp Business Account event
  changes[]                   field = "messages"
    value
      contacts[]              profile.name + wa_id of the sender
      messages[]              id (wamid...), from, type, text.body
      statuses[]              delivered/read receipts (we ignore these)
```

We also handle `button` replies (`button.text`) and `interactive` replies
(`interactive.button_reply.title` / `list_reply.title`), so when we later add
"Book free demo" buttons, taps become leads too. Non-text messages
(image/audio) are logged and ignored for now.

**Course detection** is deliberately simple: keyword regexes
(`CA Foundation`, `CMA`, `CS`, `NEET`, `JEE`, `Java`, ...) over the message
text; if nothing matches, the message itself (truncated) becomes the course
interest. Note `\bCA\b` word boundaries — without them "can" would match "CA".

## Concept 4 — Idempotency (Meta retries!)

If our server is slow or answers non-200, Meta **retries the same webhook**.
Without protection, one student message = two leads + two auto-replies.
Every message has a unique id (`wamid...`); we remember processed ids in a
`ConcurrentHashMap` set and skip duplicates:

```java
if (!messageId.isBlank() && !processedMessageIds.add(messageId)) {
    log.info("duplicate message id={} — skipping", messageId);
    return; // still answer 200 to Meta
}
```

`Set.add` returns `false` if the id was already there — one atomic check.
Production upgrade: store the message id in a database column with a
`UNIQUE` constraint, because in-memory dedupe is lost on restart.

Also notice: we **always answer 200** to a valid Meta event, even if sending
the auto-reply failed. A non-200 makes Meta retry, which helps nobody — the
failure is logged for us to fix instead.

## Concept 5 — Sending the reply (Cloud API client)

```java
restClient.post()
    .uri("/{version}/{phoneNumberId}/messages", apiVersion, phoneNumberId)
    .header("Authorization", "Bearer " + accessToken)
    .contentType(MediaType.APPLICATION_JSON)
    .body(Map.of(
        "messaging_product", "whatsapp",
        "recipient_type", "individual",
        "to", to,
        "type", "text",
        "text", Map.of("body", body)))
    .retrieve()
    .body(String.class);
```

- `phoneNumberId` is **not** the phone number — it is the ID from API Setup.
- The token is read from `WHATSAPP_ACCESS_TOKEN`, never hard-coded, never logged.
- If token/phone-id are missing → log `[WhatsApp simulated send]` and return.
  This is why local tests and the dashboard work with zero Meta setup.
- Send errors are caught and logged, never thrown into the webhook.

## Concept 6 — The 24-hour window and templates

WhatsApp's most important business rule:

- Student messages first → a **24-hour customer service window** opens.
  Inside it, you can send free-form text (our auto-reply). Each new student
  message resets the 24 hours.
- Outside the window, a business may only send **pre-approved template**
  messages (Meta reviews them first), e.g. a demo-class reminder.

Our flow is safe by design: the student always messages first, so the
auto-reply is always inside the window. Follow-up reminders after 24 hours
will need templates — that is a later stage.

**Pricing (India):** service replies are free for the first 1,000 per
business number per month, then ₹0.115 each. Marketing templates ₹0.8631
each. Client answer: "Meta charges paise per message; you pay Meta directly,
my fee is for the system."

## Common errors (you will meet these)

| Error | Meaning | Fix |
|---|---|---|
| Webhook "couldn't be validated" in dashboard | Verify token mismatch, app not running, or ngrok URL wrong/expired | Same token in env + dashboard; app running on 8080; fresh `ngrok http 8080` URL; callback path exactly `/api/webhooks/whatsapp` |
| `131030` Recipient phone number not in allowed list | Test number can only message numbers added under **To** in API Setup | Add your number in API Setup and enter the code |
| `190` / "Invalid OAuth access token" | Temporary token expired (~1 day) | Generate a new token in API Setup, update env var, restart app. Permanent fix: system-user token |
| Signature mismatch 403 in our logs | Wrong `WHATSAPP_APP_SECRET`, or body modified in transit | Copy App Secret from App Settings → Basic; restart app after changing env |
| Message received but no auto-reply | Token/phone-id env missing (check for `[WhatsApp simulated send]` in logs), or 24h window closed | Set env vars in the **same terminal** that runs Maven; message the test number first |
| Lead created twice | App restarted between Meta retries (in-memory dedupe lost) | Expected in demo; production uses DB unique message id |
| ngrok URL changed after restart | Free ngrok URLs are temporary | Update callback URL in Meta dashboard each time, or use a reserved domain / deploy to AWS |

## Security rules to remember

1. **Never register your personal number as the API sender** — it stops
   working in the normal WhatsApp app. Test number = sender, your number =
   recipient. Client's business number = sender in production.
2. Secrets live in **environment variables**, never in code or GitHub.
3. Verify the signature before trusting any webhook payload.
4. Always answer Meta 200 quickly; do slow work after (later: queue/async).

## Check questions (answer in your own words)

1. Meta saves your webhook URL only after the GET handshake. What three
   `hub.*` values does Meta send, and what exactly must our server return?
2. Why does the controller read `@RequestBody byte[]` instead of letting
   Spring parse the JSON into a DTO first? What would break?
3. A student sends one message but Meta delivers the webhook twice. Walk
   through what our code does the second time, and why the student still
   gets only one auto-reply.
4. A counsellor wants to message a student 3 days after their enquiry with a
   fee offer. Why can't we just send free-form text, and what must we use
   instead? Roughly what does it cost in India?
5. Your auto-reply stops working and logs show error `190`. What happened,
   how do you fix it today, and what is the permanent production fix?
