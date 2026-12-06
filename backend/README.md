# Service Hub backend (Spring Boot 4.2, Java 21, MongoDB)

Auth only for now: register, log in, who am I, log out. Server-side sessions are stored in MongoDB, in the `servicehub` database.

## Requirements

- JDK 21 or newer (`java -version`). The code targets Java 21.
- Docker Desktop, running. It's used by `docker-compose.yml` and by the tests (Testcontainers).
- Maven is **not** needed: use the wrapper `mvnw.cmd`, which downloads Maven 3.9.11 on first use.

## Run it on Windows (PowerShell)

```powershell
cd "C:\Users\USER\Desktop\MyProjects\Chisom service hub\Service-hub\backend"
```

1. Start MongoDB (single-node replica set) and wait until it reports `healthy`:
   ```powershell
   docker compose up -d
   docker compose ps
   ```
2. Run the API with the `local` profile. MongoDB listens on **27018** (not 27017), so it never clashes with a MongoDB already installed on your computer. If port 8080 is taken, set `$env:PORT="8090"` first. The profile allows cookies over plain http://localhost.
   ```powershell
   .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
   ```
   The API is at http://localhost:8080. Check it with:
   ```powershell
   Invoke-RestMethod http://localhost:8080/health
   ```
3. Run all tests. Docker must be running; a throwaway MongoDB container is started automatically.
   ```powershell
   .\mvnw.cmd test
   ```
   **If Docker won't start**, run the tests against a MongoDB you start yourself (it must be a replica set). With MongoDB 8 installed, in a second terminal:
   ```powershell
   mkdir $env:TEMP\sh-test-db -Force; & "C:\Program Files\MongoDB\Server\8.0\bin\mongod.exe" --replSet rs0 --port 27019 --bind_ip 127.0.0.1 --dbpath $env:TEMP\sh-test-db
   ```
   Once, to make it a replica set: `mongosh --port 27019 --eval "rs.initiate()"`. Then:
   ```powershell
   $env:SPRING_MONGODB_URI="mongodb://127.0.0.1:27019/servicehub-test?replicaSet=rs0"; .\mvnw.cmd test
   ```
   When `SPRING_MONGODB_URI` is set the Docker container is skipped. Drop the `servicehub-test` database between runs if a migration changed.
4. Stop MongoDB (`-v` also deletes its data):
   ```powershell
   docker compose down
   ```

## Why MongoDB runs as a replica set

MongoDB only allows **multi-document transactions** on a replica set; a standalone server refuses them. Later features need them, for example "record the connection-fee payment **and** unlock both phone numbers" must happen together or not at all. A one-member replica set gives local development the same behaviour as production. The compose healthcheck runs `rs.initiate()` once, on first start.

## Upgrading from the solar version

The database was renamed from `solar` to `servicehub`, and the container from `solar-mongo` to `servicehub-mongo`. The app creates the new database and its indexes by itself on first start. If you ever ran the solar version, remove the old container and database:

```powershell
docker rm -f solar-mongo
docker compose up -d
docker compose exec mongo mongosh --port 27018 --quiet --eval "db.getSiblingDB('solar').dropDatabase()"
```

The first command fails harmlessly with "No such container" if the old container never existed.

## API

All routes are under `/api/v1`. Every `POST` needs the CSRF token: send the value of the `XSRF-TOKEN` cookie in an `X-XSRF-TOKEN` header.

| Method | Path | Who | Result |
|---|---|---|---|
| GET | `/auth/csrf` | anyone | `{ token, headerName, parameterName }`, and sets the `XSRF-TOKEN` cookie |
| POST | `/auth/register` | anyone | `201` with the user. The account is always a CUSTOMER; roles in the body are ignored |
| POST | `/auth/login` | anyone | `200` with the user, sets the `SESSION` cookie (HttpOnly), and replaces the CSRF token |
| GET | `/me` | logged in | `200` with the user, or `401` |
| POST | `/auth/logout` | anyone | `204`; the session is deleted from MongoDB |

Register body: `{ "fullName", "email", "password", "intent" }`, where `intent` is `customer` (default) or `provider`. It only decides where the app sends the user after their first login; it never grants a role.

User JSON: `{ "id", "fullName", "email", "intent", "roles": ["CUSTOMER"] }`

Frontend flow: `GET /auth/csrf` on start → `POST /auth/login` → `GET /auth/csrf` again (login and logout both replace the token).

### Categories, artisan profiles and work images (stage 2)

| Method | Path | Who | Result |
|---|---|---|---|
| GET | `/categories` | anyone | The enabled services (Electrician, Plumber, AC technician, Cleaner, Painter) |
| GET | `/providers` | anyone | Published profiles only. Filters: `category`, `state`, `area`, `maxPriceKobo`, `available=true`, `q`; `sort` = `recommended`, `price_asc`, `price_desc`, `experience`, `newest`; `page`, `size` (max 50) |
| GET | `/providers/{id}` | anyone | One published profile, or `404` (unpublished profiles look exactly like missing ones) |
| GET | `/me/provider` | logged in | Your own profile with owner fields (phone), or `404` |
| POST | `/providers` | logged in | `201`; creates your profile, unpublished. One per account (`409 PROFILE_EXISTS`) |
| PATCH | `/providers/{id}` | owner | Changes only the fields you send; anyone else gets `403` |
| POST | `/providers/{id}/publication` | owner | `{ "published": true }` shows the profile in search |
| PUT | `/admin/providers/{id}/verification` | ADMIN | `{ "idChecked", "guarantorChecked", "referencesChecked", "note" }` |
| POST | `/work-images` | logged in | multipart field `file`; JPG, PNG or WebP up to 5 MB (checked by content, not by name); `201 { id }` |
| GET | `/work-images/{id}` | owner, or anyone once on a published profile | the image bytes |
| DELETE | `/work-images/{id}` | owner | `204` |

Rules worth knowing:
- **Money is in kobo** (`priceKobo`, a whole number; ₦1 = 100 kobo), so there are no rounding errors.
- **Public profiles never contain a phone number, email, owner id or social links.** Bios and service text that contain contact details are rejected (`VALIDATION_FAILED`), so artisans can't go around the connection fee.
- **Verification is admin-only.** It is not part of the create/update body at all, so an artisan cannot mark themselves as checked.
- **Images** go through the `ImageStorage` interface. `LocalDiskImageStorage` writes to `app.storage.local-dir` (default `./data/uploads`, git-ignored); a Cloudinary or S3 class can replace it later without touching the controllers.
- **Demo artisans:** with `app.demo-data.enabled=true` (on in the `local` profile, off by default and in tests) the 12 fictional artisans from `src/main/resources/demo/providers.json` are added on startup as published profiles marked `demo`.
- Categories, their request questions and demo artisans are exported from the frontend data with `node scripts/export-seed-data.mjs` (run from the project root), so both sides use the same list.

### Free requests (stage 3)

| Method | Path | Who | Result |
|---|---|---|---|
| GET | `/connection-fee` | anyone | `{ amountKobo: 100000, currency: "NGN" }`, the server's price |
| POST | `/requests` | logged in | Header `Idempotency-Key` (new per request) required. `201` with your request, `pending`. The same key again returns the first request with `200` and `Idempotent-Replayed: true`; the same key with different content is `409 IDEMPOTENCY_KEY_REUSED` |
| GET | `/requests` | logged in | Your own requests, newest first |
| GET | `/requests/{id}` | its customer or artisan | Customer view for the customer, locked view for the artisan, `404` for anyone else |
| GET | `/providers/{id}/requests` | profile owner | The artisan's inbox (locked view); another account gets `403` |
| POST | `/requests/{id}/provider-response` | its artisan | `{ "response": "available" \| "declined" }`. Free, only from `pending` |
| POST | `/requests/{id}/cancel` | its customer | Only from `pending` or `available` |

How it is kept safe:
- **Private details live apart.** Name, phone, email and exact address go to `request_private_details`. Artisan-facing code only reads `service_requests`, and the locked DTO is built from that alone, so it cannot include them. Free-text answers containing a phone number, email or link are rejected (`answers.<key>`).
- **Answers are checked against the category's questions** (required, select options, numbers, dates not in the past, unknown questions rejected).
- **State changes are atomic:** one `findAndModify` with the allowed starting state in its filter, inside a transaction. Racing clicks: one wins, the others get `409 REQUEST_STATE_CONFLICT`. Repeating the same answer is harmless (`200`).
- Requests to demo artisans are accepted but stay `pending`: demo profiles have no owner account to reply.

### Notifications (email)

The artisan is told about each new request, the customer about each reply. The notification is saved in `outbox_events` **in the same transaction** as the change, then sent every 5 seconds; failures are retried (1, 2, 4, 8 min), after 5 attempts it is marked `FAILED`. Emails contain no contact details, and recipient addresses are looked up at send time.

| Variable | Default | Meaning |
|---|---|---|
| `MAIL_MODE` | `log` | `log` writes emails to the server log only (development). `smtp` sends them |
| `SPRING_MAIL_HOST`, `SPRING_MAIL_PORT`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | — | Your SMTP server (only for `smtp`) |
| `MAIL_FROM` | `Service Hub <no-reply@servicehub.local>` | Sender |
| `PUBLIC_URL` | `http://127.0.0.1:5173` | Where links in emails point |

### Errors

Every error has the same shape (`Content-Type: application/problem+json`):

```json
{ "type": "about:blank", "title": "Some fields need attention", "status": 400,
  "code": "VALIDATION_FAILED", "detail": "Check the highlighted fields.",
  "instance": "/api/v1/auth/register",
  "errors": [{ "field": "password", "message": "Use 8 to 72 characters." }] }
```

Branch on `code`, never on the text. The codes are:

| Code | Status |
|---|---|
| `VALIDATION_FAILED` | 400 |
| `MALFORMED_REQUEST` | 400 |
| `UNAUTHENTICATED` | 401 |
| `INVALID_CREDENTIALS` | 401 |
| `CSRF_INVALID` | 403 |
| `FORBIDDEN` | 403 |
| `NOT_FOUND` | 404 |
| `METHOD_NOT_ALLOWED` | 405 |
| `EMAIL_TAKEN` | 409 |
| `TOO_MANY_ATTEMPTS` | 429, with a `Retry-After` header in seconds |
| `INTERNAL_ERROR` | 500 |

## Paying the connection fee (stage 4)

Payments go through a `PaymentProvider` interface (`createCheckout`, `verifyPayment`, `handleWebhook`, `refund`). Pick one with `PAYMENTS_PROVIDER`:

| Value | What happens |
|---|---|
| `simulated` (default) | A demo gateway inside the app. "Connect for ₦1,000" opens `/demo-checkout/<reference>` with **Simulate success** / **Simulate failure**. No money moves; the app shows a "Demo mode – no real money is taken" banner. No keys needed. |
| `paystack` | The real Paystack API. Needs `PAYSTACK_SECRET_KEY`; the app refuses to start without it, and refuses `sk_live_` keys unless `PAYSTACK_ALLOW_LIVE=true`. |

| Method | Path | Who | Result |
|---|---|---|---|
| POST | `/requests/{id}/payment-checkout` | the request's customer | Header `Idempotency-Key`. Only when the artisan said `available`. Returns `{ reference, checkoutUrl, amountKobo, demoMode }`. An open checkout is reused |
| GET | `/requests/{id}/connection` | its customer or artisan | `state`: `unpaid`, `checkout_pending`, `confirmed`, `failed`, `review_required`, `refund_pending` |
| POST | `/payments/{reference}/verify` | the order's customer | Asks the gateway what happened, then applies it (after the redirect back) |
| POST | `/payments/webhook` | the gateway | No session or CSRF; the signature on the raw body is checked (`401 INVALID_SIGNATURE` otherwise) |
| GET / POST | `/demo-checkout/{reference}`, `/demo-checkout/{reference}/outcome` | the order's customer | Simulated gateway only |

The same rules for both gateways, all in `PaymentService`:
- **The price is the server's** (`app.connection-fee.kobo`, 100000), copied onto the order. No endpoint takes an amount or a "paid" flag from the browser.
- **One order per request** (unique index on `requestId`), each attempt with a **unique reference** (unique index on `references`). After a failure the customer can try again on the same order with a new reference.
- **Success is only believed after `verifyPayment` asks the gateway.** The demo buttons only change the simulated gateway's own record (`simulated_charges`), like paying at Paystack; the server then verifies it the same way.
- **Amount and currency must match exactly**, otherwise the order becomes `review_required` and nothing is granted.
- **Exactly once, in one MongoDB transaction:** the gateway transaction id is recorded once (`payment_transactions._id`), the order moves to `confirmed` once, the request moves `available → connected` once, and `request_connections` gets one row (`_id` = request id). Repeats, double clicks, refreshes and duplicate webhooks change nothing. Webhook events are remembered in `payment_webhook_events`.
- **Paid after cancelling?** The money is recorded, the request stays `cancelled`, the order becomes `refund_pending`. No connection.

**Later: split payments.** `CheckoutRequest.split` (artisan subaccount code + platform share) maps to Paystack's `subaccount` / `transaction_charge`, and `PaymentOrder.settlement.payoutStatus` (`not_applicable` now; later `held` → `released` after the job) covers a delayed "protected" release, without changing the order states or the interface.

### Trying Paystack later (free test keys, no real money)

1. Create a free account at paystack.com. Test mode works before your business is verified. In the dashboard (test mode) copy the **test secret key** (`sk_test_…`) from Settings → API Keys & Webhooks.
2. Start the backend with Paystack switched on (PowerShell, in `backend`):
   ```powershell
   $env:PAYMENTS_PROVIDER="paystack"; $env:PAYSTACK_SECRET_KEY="sk_test_your_key"; $env:PUBLIC_URL="http://127.0.0.1:5173"; .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
   ```
   "Connect for ₦1,000" now opens Paystack's checkout. Pay with one of Paystack's test cards (listed at https://paystack.com/docs/payments/test-payments/). Paystack sends the customer back to `/payment-return`, which asks our server to verify.
3. Webhooks (optional; the redirect alone already works): Paystack must reach your computer over HTTPS, so use a tunnel. With Cloudflare's free `cloudflared`:
   ```powershell
   cloudflared tunnel --url http://localhost:8080
   ```
   It prints an address like `https://something.trycloudflare.com`. In the Paystack dashboard (test mode) set the webhook URL to `https://something.trycloudflare.com/api/v1/payments/webhook`. (`ngrok http 8080` works the same way.) If the dashboard gives you a webhook signing secret (`whsec_…`, Developers → API configuration), also set `$env:PAYSTACK_WEBHOOK_SECRET="whsec_…"` to use the newer timestamped `Paystack-Signature` header.
4. Switch back to the demo any time by removing `PAYMENTS_PROVIDER` (or setting it to `simulated`).

Never put keys in Git, `application.yml` or the frontend. Keep them in environment variables.

## Contacts, chat and the job (stage 5)

Only for the pair that paid. Every call checks again (`ConnectionAccess`): you must be the request's customer or artisan (otherwise `404`), and a paid connection with communication switched on must exist in `request_connections` (otherwise `403 COMMUNICATION_LOCKED`). A later refund (stage 6) switches communication off, and the next call is refused.

| Method | Path | Who | Result |
|---|---|---|---|
| GET | `/requests/{id}/contact` | the paid pair | Customer gets the artisan's name and phone. Artisan gets the customer's name, phone, email and exact address |
| GET | `/requests/{id}/messages` | the paid pair | The conversation, oldest first. Each message has `role` (`customer`/`provider`) and `mine` |
| POST | `/requests/{id}/messages` | the paid pair | `{ "body", "clientMessageId" }`. 1–2,000 characters, plain text. The same `clientMessageId` again is stored once. 20 messages a minute per person (`429` after that) |
| PATCH | `/requests/{id}/job-status` | the paid pair | `{ "status": "accepted" | "in_progress" | "completed" }` ("Mark agreed" is `accepted`), one step at a time; skipping a step is `409` |

The browser checks for new messages every 10 seconds while a chat is open. The other person gets a "New message" email through the outbox, **at most one per conversation per 15 minutes**, without the message text.

## Support reviews, refunds and Contact us (stage 6)

**Policy shown to customers:** if the artisan has not engaged after you paid, ask us to review it. Staff see how many hours have passed since you connected and how many messages the artisan sent. The chat stays open during the review. Staff decide **refund** or **no refund**.

| Method | Path | Who | Result |
|---|---|---|---|
| POST | `/requests/{id}/support` | the paid customer | `{ "reason" }` (10–1,000 characters). One review per request (asking again returns it); the request becomes `refund_required` and support is emailed |
| GET | `/requests/{id}/support` | its customer or artisan | `open`, `resolved_no_refund`, `refund_processing`, `refund_failed` or `refunded` (still readable after the chat closes) |
| GET | `/admin/support` | ADMIN | Reviews with evidence, plus payments that arrived after a cancellation |
| POST | `/admin/support/{caseId}/decision` | ADMIN | `{ "decision": "refund" \| "no_refund", "note" }`. No refund sends the request back to `connected` |
| POST | `/admin/orders/{orderId}/refund`, `…/refund/check` | ADMIN | Refund a payment without a review (paid after cancelling); ask the gateway about a pending refund |
| POST | `/contact` | anyone | `{ name, email, message, requestId? }` → `202 { received: true, delivered: false }` |

Refunds (`RefundService`, through the same `PaymentProvider`):
- **One refund per order** (`refunds._id` = order id), never more than the verified amount paid. Its reference is fixed and reused on every retry, so the gateway can't refund twice.
- **Nothing says "refunded" until the gateway reports `processed`.** A failed call leaves the refund `failed` and the review `refund_failed` (staff can retry); a pending one stays `processing` until "Check refund" confirms it.
- Once confirmed, in one transaction: the order and request become `refunded` (a cancelled request stays `cancelled`), chat and contacts are switched off, the review closes, and the customer is emailed. Contact details already seen can't be taken back.

Contact us: the message is **saved first** (`contact_submissions`, status `received`), then emailed to `SUPPORT_EMAIL` through the outbox; only then does it become `delivered`. The queued email holds only the submission id. Spam protection: 5 messages per hour per IP and a hidden `website` field.

| Variable | Default | Meaning |
|---|---|---|
| `SUPPORT_EMAIL` | `support@servicehub.local` | Where reviews and Contact us messages are emailed (the "team address") |

## The admin area (/admin)

Open http://127.0.0.1:5173/admin while logged in as an ADMIN (an **Admin** link appears in your account menu). Everyone else gets "Staff only", and the server answers `403` to every admin call whatever the browser does.

| Tab | What you can do | API (all ADMIN only) |
|---|---|---|
| Overview | Weekly numbers for the last 8 weeks: requests, "available" replies, declined, **paid connections, pay rate (paid ÷ available)**, fees, refunds. Says "Simulated payments" while the demo gateway is on. Recent admin activity | `GET /admin/stats?weeks=8`, `GET /admin/audit` |
| Artisans | Tick/untick ID, guarantor and references checks (the public "ID and guarantor checked" badge follows), unpublish a listing (reason required) or publish it again; filter by not verified / published / unpublished / demo | `GET /admin/providers?filter=&q=`, `PUT /admin/providers/{id}/verification`, `POST /admin/providers/{id}/publication` |
| Support & refunds | "The artisan didn't respond" reviews: approve a refund (through `PaymentProvider.refund`; shows "Refunded" only after the provider confirms, labelled simulated in demo mode) or deny it | see stage 6 |
| Messages | Contact us messages, mark them handled | `GET /admin/contact?status=open\|handled\|all`, `POST /admin/contact/{id}/handled` |

**Every admin action is recorded.** `AdminAuditInterceptor` writes one `audit_events` row for every call to `/api/v1/admin/**` (who, method and route, record id, HTTP result; never the request body). Changes also get a specific event (`artisan.verification`, `artisan.unpublished`, `support.refund`, `refund.processed`, `contact.handled`, …).

### Creating the first ADMIN safely

Nobody can give themselves ADMIN through the app. For the very first one:

1. Register a normal account in the app with **your own strong password** (e.g. `owner@yourdomain.ng`).
2. Stop the backend and start it once with that email:
   ```powershell
   $env:ADMIN_BOOTSTRAP_EMAIL="owner@yourdomain.ng"; .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
   ```
   The log says `First admin created for account …`.
3. Remove the variable (`Remove-Item Env:ADMIN_BOOTSTRAP_EMAIL`, and from your hosting settings), restart, then **log out and in again**; the Admin link appears.

Why this is safe: it never creates an account or a password (it only promotes an account that already exists, whose password only you know); it does nothing if **any** admin already exists, so forgetting to remove it can't be used to add another admin later; only someone who controls the server's settings can set it; and the promotion is written to `audit_events`.

Further admins: an existing admin's team member registers normally, then you add the role in the database and they log in again:
```powershell
docker exec -it servicehub-mongo mongosh servicehub --eval "db.users.updateOne({email:'teammate@example.com'},{`$addToSet:{roles:'ADMIN'}})"
```
Remove it the same way with `$pull`. Keep the number of admins small.

### Audit and retention

`audit_events` records who did what, with ids and short facts only (never phone numbers, emails or message text): contact details viewed, reviews opened, decisions, refund attempts and results, Contact us submissions. Kept without expiry.

| Data | Kept |
|---|---|
| `contact_submissions` | 365 days, then deleted automatically (TTL index) |
| `payment_webhook_events` | 90 days (TTL index) |
| `sessions` | 7 days of inactivity |
| Requests, private details, messages, payments, refunds, reviews, audit | Kept, because disputes and accounts need them. Decide a deletion policy (for example on account deletion) before launch |

## Passwords and email confirmation

| Method | Path | Who | Result |
|---|---|---|---|
| POST | `/auth/password-reset` | anyone | `{ "email" }` → always `202` with the same message, whether or not the account exists. Emails a link valid **30 minutes** |
| POST | `/auth/reset-password` | anyone with the link | `{ "token", "password" }`. Sets the password, confirms the email, and **signs out every session** of that account |
| POST | `/auth/verify-email` | anyone with the link | `{ "token" }` (link sent at sign-up, valid **24 hours**) |
| POST | `/auth/resend-verification` | logged in | A new confirmation link (the old one stops working) |

The links carry 32 random bytes; the database (`account_tokens`) stores only their **SHA-256 hash**, so a copy of the database can't be used to take over accounts. Each link works **once** (one atomic update), a new link cancels older unused ones, and expired ones are deleted by a TTL index. These emails are sent directly, not through the outbox, so the raw token is never stored. The frontend removes the token from the address bar as soon as the page opens.

Signing out after a reset: the account's sessions are deleted, and because a request that is still running can save its session back, every login session that started **before the last password change** (`users.credentialsChangedAt`) is also refused on its next request (`StaleSessionFilter`).

`/me` now includes `emailVerified`. With `REQUIRE_VERIFIED_EMAIL=true` (default; required in production; off in the `local` profile) **sending a request and creating an artisan profile need a confirmed email** (`403 EMAIL_NOT_VERIFIED`); the app shows a banner with "Send a new link". Locally (`MAIL_MODE=log`) the links appear in the server log. Accounts made before this feature are unconfirmed: in production they confirm through the banner.

## Reviews

| Method | Path | Who | Result |
|---|---|---|---|
| POST | `/requests/{id}/review` | the customer who paid for this request, once the job is `completed` | `{ "rating": 1-5, "comment" }`. One per request (`409` after that). No contact details in the text |
| GET | `/requests/{id}/review` | its customer or artisan | The review, or `404` |
| POST | `/reviews/{id}/reply` | the artisan who received it | `{ "text" }`, once |
| GET | `/providers/{id}/reviews` | anyone | Visible reviews, newest first; the author shows as first name + last initial |
| GET / POST | `/admin/reviews?status=low|visible|hidden`, `/admin/reviews/{id}/visibility` | ADMIN | Hide (reason required) or show again |

The review id is the request id, so MongoDB itself guarantees one review per job. The artisan's `rating` and `reviewCount` are **recalculated on the server** from the visible reviews after every new, hidden or re-shown review (in the same transaction); the profile endpoints never accept them. Either person in the paid pair can move the job to "started" and "done" in the chat.

## Production gate (stage 7)

### Going live checklist

Start the backend with the `prod` profile. **`ProductionGuard` refuses to start** and lists every problem until all of these are true:

| Setting | Must be |
|---|---|
| `PAYMENTS_PROVIDER` | `paystack`, with a live `PAYSTACK_SECRET_KEY` (`sk_live_…`) and `PAYSTACK_ALLOW_LIVE=true` (no simulated gateway, no test key) |
| `app.demo-data.enabled` | `false` (the prod profile sets it): no fictional artisans |
| `MAIL_MODE` / `SPRING_MAIL_HOST` | `smtp` and a real mail server |
| `COOKIE_SECURE` | `true` (prod default) |
| `PUBLIC_URL` | starts with `https://` |
| `ADMIN_MFA_REQUIRED` | `true` (prod default): staff two-step login |
| `MFA_ENCRYPTION_KEY` | set (32 random bytes, base64; see below) |
| `ADMIN_BOOTSTRAP_EMAIL` | removed once the first admin exists |
| `MONGODB_URI` | your production database, not `localhost:27018` |

```powershell
.\mvnw.cmd -DskipTests package
```
```powershell
$env:SPRING_PROFILES_ACTIVE="prod"; java -jar target\servicehub-backend-0.1.0-SNAPSHOT.jar
```
The `prod` profile also sets `server.forward-headers-strategy=framework`, so behind an HTTPS proxy (Render, Railway, nginx…) the app sees the real visitor IP (for rate limits) and HTTPS (for HSTS and secure cookies). Serve the React build from the same domain, and set these headers for the site at the proxy:
`Content-Security-Policy: default-src 'self'; img-src 'self' data:; style-src 'self' 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'self'` (add Paystack's checkout domain to `form-action`/`frame-src` if you embed it).

API responses already carry `Content-Security-Policy: default-src 'none'; frame-ancestors 'none'`, `Referrer-Policy: no-referrer`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, and HSTS over HTTPS.

### Rate limits

Counted per account (or per IP when logged out) in the `rate_limits` collection, so **every server shares them**; old windows are deleted automatically. Over the limit: `429 TOO_MANY_ATTEMPTS` with `Retry-After`. Tune them in `RateLimitInterceptor.RULES`.

| Action | Limit |
|---|---|
| Register | 10 per hour per IP |
| Log in | 60 per 15 min per IP (plus 5 wrong passwords per email) |
| Search artisans | 300 per minute per IP |
| Send a request / reply | 20 / 120 per hour per account |
| Start checkout / verify payment | 10 / 60 per hour per account |
| Read contacts | 120 per hour per account |
| Ask for a review | 5 per day per account |
| Contact us | 5 per hour per IP |
| Upload a photo | 60 per hour per account |
| Staff two-step codes | 10 per 15 min per account |
| Chat | 20 messages per minute per person (in the chat service), and 200 per hour per account |
| Mark job status | 60 per hour per account |

The wrong-password counter (`LoginRateLimiter`) is still per server; the shared login-per-IP limit above backs it up.

### Photo uploads

Every upload is **decoded and re-written** before it is stored: the size in pixels is read first (100 to 8000 per side, so a "decompression bomb" is refused before decoding), then JPEG and PNG pixels are written to a fresh file, which **drops all metadata, including GPS location**. Java can't decode WebP, so for WebP the container and dimensions are checked and the `EXIF`/`XMP` chunks are removed. New photos appear in **Admin → Photos**; rejecting one hides it immediately and removes it from every profile.

### Staff two-step login

With `ADMIN_MFA_REQUIRED=true` (always in production), each admin sets up an authenticator app once (Admin → "Set up two-step login": type the key, or open the `otpauth` link on the phone, then enter the 6-digit code), and enters a fresh code once per login session (valid 12 hours). Codes can't be reused. The secret is stored AES-GCM encrypted with `MFA_ENCRYPTION_KEY`; generate one:
```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```
Keep it with your other secrets. If it is lost or changed, staff set up two-step login again (delete their row in `admin_mfa`). Locally it is optional (`local` profile) and a built-in development key is used, with a warning in the log.

### Backups and restore

Run from the project root (needs Docker and the `servicehub-mongo` container):
```powershell
.\scripts\backup.ps1
```
```powershell
.\scripts\restore-drill.ps1 -Archive backups\servicehub-<date>.archive.gz
```
`backup.ps1` makes a compressed `mongodump` archive in `backups\` (git-ignored). `restore-drill.ps1` restores it into a separate `servicehub_restore_check` database, compares every collection's count with the live one, prints `RESTORE DRILL PASSED` or `FAILED`, and deletes the check database; it never touches live data. `restore.ps1` really restores (stop the backend first; it asks you to type the database name). Also back up the uploads folder (`UPLOAD_DIR`), keep copies off the server, and run the drill regularly. In production, prefer your host's managed MongoDB backups and still run a restore drill.

## Online demo (Render + Atlas + Vercel)

Step by step in [../DEPLOYMENT.md](../DEPLOYMENT.md). What the backend adds for it:

| Setting | What it does |
|---|---|
| `SPRING_PROFILES_ACTIVE=demo` | Production security (secure cookies, staff two-step login, rate limits, real client IP behind proxies) with **simulated payments or Paystack TEST keys only**. `ProductionGuard` refuses to start with a live key, local photo storage, a localhost database, or email confirmation without email. |
| `IMAGE_STORAGE=cloudinary` + `CLOUDINARY_URL` | Work photos in Cloudinary as private ("authenticated") images, fetched by the server with a signed URL (`CloudinaryImageStorage`). Default `local` = disk. |
| `ALLOWED_ORIGINS` | Websites allowed by CORS (comma-separated, never `*`). Default: `PUBLIC_URL`. Not needed when the frontend forwards `/api`. |
| `DEMO_DATA` | Demo profile only: the 12 fictional "Demo listing" artisans (default true). |
| `/health` | The only actuator endpoint, for Render's health check: `{"status":"UP"}`, no details. |
| Logs | Outside `local`, emails, Nigerian phone numbers, link tokens and Paystack keys are masked in every log line (`logback-spring.xml`). |
| `Dockerfile` | Multi-stage build; JVM sized for 512 MB. Backups of Atlas: `scripts/backup-atlas.ps1` / `restore-atlas.ps1`. |

## Security choices, briefly

- **Passwords:** BCrypt, stored as `{bcrypt}$2a$…` so the algorithm can be upgraded later. Passwords are limited to 72 bytes because BCrypt ignores anything longer.
- **Sessions:** stored in the MongoDB `sessions` collection, expiring after 7 days of inactivity. The browser holds only a random ID, in an HttpOnly, SameSite=Lax cookie that is Secure outside the `local` profile.
- **Session fixation:** login always issues a new session ID and a new CSRF token.
- **Login rate limiting:** 5 wrong passwords per email and 30 attempts per IP, within 15 minutes (in memory, per server), plus the shared 60-per-15-minutes IP limit in MongoDB (see "Rate limits").
- **Roles:** only CUSTOMER and ADMIN. Registering always creates a CUSTOMER; ADMIN can never be self-assigned and is set directly in the database for now. There is no artisan role: being an artisan will come from owning a provider profile, so one account can both request and offer services.

## Database changes (migrations)

Indexes are created in code on startup, before the server accepts requests. Each change is a numbered class in `src/main/java/ng/servicehub/backend/migration`, e.g. `V001UsersIndexes`. Applied versions are recorded in `schema_migrations`. Current migrations: `V001` users indexes, `V002` removes the old TECHNICIAN role, `V003` provider/catalog/work-image indexes, `V004` seeds categories, `V005` adds request questions to categories, `V006` request and notification indexes (unique idempotency key per customer), `V007` payment indexes (one order per request, unique references), `V008` chat message indexes, `V009` support/refund/contact/audit collections and TTL retention, `V010` rate-limit expiry, staff two-step secrets and the photo review queue, `V011` review indexes, `V012` account tokens and sessions by account. To change the database, add `V013…` with the next number. Never edit a migration that has already run, and make each one safe to run twice.
