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

Indexes are created in code on startup, before the server accepts requests. Each change is a numbered class in `src/main/java/ng/servicehub/backend/migration`, e.g. `V001UsersIndexes`. Applied versions are recorded in `schema_migrations`. To change the database, add `V002…` with the next number. Never edit a migration that has already run, and make each one safe to run twice.
