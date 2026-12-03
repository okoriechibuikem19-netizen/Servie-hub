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
   Invoke-RestMethod http://localhost:8080/actuator/health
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

## Security choices, briefly

- **Passwords:** BCrypt, stored as `{bcrypt}$2a$…` so the algorithm can be upgraded later. Passwords are limited to 72 bytes because BCrypt ignores anything longer.
- **Sessions:** stored in the MongoDB `sessions` collection, expiring after 7 days of inactivity. The browser holds only a random ID, in an HttpOnly, SameSite=Lax cookie that is Secure outside the `local` profile.
- **Session fixation:** login always issues a new session ID and a new CSRF token.
- **Login rate limiting:** 5 wrong passwords per email and 30 attempts per IP, within 15 minutes. The counters are in memory, so move them to MongoDB or Redis if you run more than one server.
- **Roles:** only CUSTOMER and ADMIN. Registering always creates a CUSTOMER; ADMIN can never be self-assigned and is set directly in the database for now. There is no artisan role: being an artisan will come from owning a provider profile, so one account can both request and offer services.

## Database changes (migrations)

Indexes are created in code on startup, before the server accepts requests. Each change is a numbered class in `src/main/java/ng/servicehub/backend/migration`, e.g. `V001UsersIndexes`. Applied versions are recorded in `schema_migrations`. Current migrations: `V001` users indexes, `V002` removes the old TECHNICIAN role, `V003` provider/catalog/work-image indexes, `V004` seeds categories, `V005` adds request questions to categories, `V006` request and notification indexes (unique idempotency key per customer). To change the database, add `V007…` with the next number. Never edit a migration that has already run, and make each one safe to run twice.
