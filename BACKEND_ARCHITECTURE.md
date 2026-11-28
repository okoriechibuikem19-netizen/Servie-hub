# Service Hub: Spring Boot backend architecture

This is the implementation plan for the existing React marketplace. The Java backend described here has **not been implemented**. Create it in a new `backend/` folder; keep the working frontend in its current folders. Start with [SPRING_BOOT_INTEGRATION_GUIDE.md](SPRING_BOOT_INTEGRATION_GUIDE.md) for connection steps and ChatGPT prompts. Read [BACKEND_HANDOFF.md](BACKEND_HANDOFF.md) alongside this document for the canonical API/UI contract.

## 1. Stack and system boundary

Use **Java 21, Spring Boot 4.1.1, Maven and PostgreSQL**. Boot 4.1.1 is the stable version shown in the official documentation checked for this guide; pin it in the POM and review supported patch updates before deployment. Java 21 is a deliberate project baseline, not Boot's minimum. Generate the Maven wrapper with Spring Initializr so everybody uses the same build tooling. [Official requirements](https://docs.spring.io/spring-boot/system-requirements.html).

Start with a modular monolith: one deployed application, one relational database, packages grouped by business feature. Controllers handle HTTP; services enforce permissions and business rules; repositories handle persistence. Use Java records for DTOs and explicit mappers. Never return JPA entities from controllers. You do not need microservices, Kafka, Redis or WebSockets to deliver the initial marketplace.

```mermaid
flowchart LR
  UI[Existing React frontend] -->|HTTPS /api/v1| API[Spring Boot REST application]
  API --> DB[(PostgreSQL)]
  API --> Files[Object storage: provider work images]
  API --> Gateway[Chosen real payment provider]
  Gateway -->|Signed webhook| API
  API --> Outbox[Persistent delivery outbox]
  Outbox --> Delivery[Actual email / support integration]
```

In production, serve React and `/api` through the same HTTPS origin using a reverse proxy. This simplifies secure cookie authentication. During development, Vite may proxy `/api` to `http://localhost:8080`. Do not trust localStorage customer IDs or the frontend's provider selector as authentication.

## 2. Dependencies to select

In [Spring Initializr](https://start.spring.io/), choose Maven, Java, Jar, Java 21, group `com.originlabs`, artifact `service-hub-api`, package `com.originlabs.servicehub`. Choose the pinned stable Boot version. Use Boot's dependency management instead of assigning separate versions to Spring libraries. Boot 4 has modular starters, so use the names below. [Official starter catalogue](https://docs.spring.io/spring-boot/reference/using/build-systems.html).

| Maven group : artifact | Scope | Purpose |
| --- | --- | --- |
| `org.springframework.boot:spring-boot-starter-webmvc` | Default | REST controllers, JSON and embedded Tomcat |
| `org.springframework.boot:spring-boot-starter-validation` | Default | DTO validation with `@Valid` |
| `org.springframework.boot:spring-boot-starter-data-jpa` | Default | Hibernate, repositories and transactions |
| `org.springframework.boot:spring-boot-starter-security` | Default | Authentication, authorization, CSRF and password encoding |
| `org.springframework.boot:spring-boot-starter-session-jdbc` | Default | Database-backed login sessions across restarts/instances |
| `org.springframework.boot:spring-boot-starter-flyway` | Default | Versioned database migrations |
| `org.flywaydb:flyway-database-postgresql` | Runtime | Flyway's PostgreSQL support |
| `org.postgresql:postgresql` | Runtime | PostgreSQL JDBC driver |
| `org.springframework.boot:spring-boot-starter-actuator` | Default | Restricted health/operational endpoints |
| `org.springframework.boot:spring-boot-starter-test` | Test | JUnit, assertions and Mockito |
| `org.springframework.boot:spring-boot-starter-webmvc-test` | Test | MVC integration and HTTP security tests |
| `org.springframework.boot:spring-boot-starter-security-test` | Test | Authenticated/anonymous/CSRF test helpers |
| `org.springframework.boot:spring-boot-starter-data-jpa-test` | Test | Repository tests |
| `org.springframework.boot:spring-boot-testcontainers` | Test | Container service connections |
| `org.testcontainers:testcontainers-postgresql` | Test | PostgreSQL container for integration tests |
| `org.testcontainers:testcontainers-junit-jupiter` | Test | Container lifecycle integration with JUnit |

The Testcontainers names above match Boot 4.1.1's managed Testcontainers 2 dependencies. Do not substitute older major-version artifact names. Run integration tests against real PostgreSQL, especially for locks, unique constraints and webhook races. [Managed dependency coordinates](https://docs.spring.io/spring-boot/appendix/dependency-versions/coordinates.html), [Spring Boot Testcontainers guide](https://docs.spring.io/spring-boot/reference/testing/testcontainers.html).

Add `spring-boot-starter-mail` when you have actual SMTP credentials and a real team destination. Add the chosen storage SDK when choosing object storage. A payment SDK is optional: implement the provider's documented HTTPS API through a Spring REST client. Do not add an invented payment adapter and present it as live.

Use parent `org.springframework.boot:spring-boot-starter-parent:4.1.1`, `<java.version>21</java.version>`, and the `spring-boot-maven-plugin`. Let Initializr generate the POM, wrapper and startup class; add the listed dependencies there. Keep Lombok and extra mapping libraries optional.

## 3. Folder and file names

All Java paths below are relative to `backend/src/main/java/com/originlabs/servicehub/`. Each listed `.java` is a separate file; do not put multiple public classes in one file. Create modules in the implementation order in section 10 rather than generating empty classes all at once.

```text
backend/
  pom.xml
  mvnw
  mvnw.cmd
  .mvn/wrapper/maven-wrapper.properties
  .gitignore
  .env.example
  compose.yaml
  Dockerfile
  README.md
  src/main/java/com/originlabs/servicehub/
    ServiceHubApplication.java
    config/
      SecurityConfig.java
      CorsConfig.java
      MarketplaceProperties.java
      PaymentProperties.java
      StorageProperties.java
    common/
      ApiExceptionHandler.java
      NotFoundException.java
      ConflictException.java
      CurrentUser.java
      AuditEvent.java
      AuditEventRepository.java
      AuditService.java
      IdempotencyRecord.java
      IdempotencyRecordRepository.java
      IdempotencyService.java
    auth/
      AuthController.java
      AuthService.java
      AccountUserDetailsService.java
      PasswordResetService.java
      AccountToken.java
      AccountTokenRepository.java
      dto/RegisterRequest.java
      dto/LoginRequest.java
      dto/PasswordResetRequest.java
      dto/ResetPasswordRequest.java
      dto/SessionResponse.java
    users/
      UserAccount.java
      UserRole.java
      UserRepository.java
      UserService.java
      MeController.java
      dto/MeResponse.java
    catalogue/
      Category.java
      CategoryRepository.java
      CategoryController.java
      CategoryService.java
      CategoryQuestionValidator.java
      dto/CategoryResponse.java
    providers/
      ProviderProfile.java
      ProviderServiceListing.java
      ProviderCoverage.java
      ProviderRepository.java
      ProviderListingRepository.java
      ProviderSearchRepository.java
      ProviderController.java
      ProviderWorkspaceController.java
      ProviderService.java
      ProviderMapper.java
      dto/ProviderSearchQuery.java
      dto/PublicProviderResponse.java
      dto/ProviderWorkspaceResponse.java
      dto/CreateProviderRequest.java
      dto/UpdateProviderRequest.java
      dto/ProviderListingRequest.java
    requests/
      ServiceRequest.java
      RequestPrivateDetails.java
      RequestStatus.java
      JobStatus.java
      ProviderResponse.java
      ProviderResponseRepository.java
      ServiceRequestRepository.java
      RequestPrivateDetailsRepository.java
      RequestController.java
      ProviderRequestController.java
      RequestService.java
      RequestAccessPolicy.java
      RequestMapper.java
      RequestPreviewSanitizer.java
      dto/CreateServiceRequest.java
      dto/ProviderResponseRequest.java
      dto/UpdateJobStatusRequest.java
      dto/CustomerRequestResponse.java
      dto/LockedProviderRequestResponse.java
      dto/ConnectedRequestResponse.java
    connections/
      RequestConnection.java
      ConnectionRepository.java
      ConnectionService.java
      ContactController.java
      dto/CounterpartyContactResponse.java
    payments/
      PaymentOrder.java
      PaymentStatus.java
      PaymentOrderRepository.java
      PaymentTransaction.java
      PaymentTransactionRepository.java
      PaymentWebhookEvent.java
      PaymentWebhookEventRepository.java
      PricingService.java
      PaymentService.java
      PaymentConfirmationService.java
      PaymentReconciliationJob.java
      PaymentController.java
      PaymentWebhookController.java
      PaymentGateway.java
      WebhookVerifier.java
      dto/CheckoutResponse.java
      dto/PaymentStatusResponse.java
      gateway/ProviderPaymentGateway.java
      gateway/ProviderWebhookVerifier.java
    messaging/
      RequestMessage.java
      MessageRepository.java
      MessageController.java
      MessageService.java
      dto/SendMessageRequest.java
      dto/MessageResponse.java
    support/
      SupportCase.java
      SupportCaseRepository.java
      Refund.java
      RefundRepository.java
      SupportController.java
      AdminSupportController.java
      SupportService.java
      RefundService.java
      RefundReconciliationJob.java
      dto/CreateSupportCaseRequest.java
      dto/SupportCaseResponse.java
      dto/RefundDecisionRequest.java
    contact/
      ContactSubmission.java
      ContactRepository.java
      ContactController.java
      ContactService.java
      dto/SubmitContactRequest.java
      dto/ContactSubmissionResponse.java
    media/
      ProviderWorkImage.java
      WorkImageRepository.java
      MediaController.java
      MediaService.java
      ObjectStorage.java
      StorageAdapter.java
    locations/
      LocationController.java
      LocationService.java
      GeocodingClient.java
      dto/LocationResponse.java
    delivery/
      OutboxEvent.java
      OutboxRepository.java
      OutboxDispatcher.java
      NotificationDelivery.java
      EmailNotificationDelivery.java
  src/main/resources/
    application.yml
    application-local.yml
    application-prod.yml
    db/migration/
      V1__create_accounts_and_sessions.sql
      V2__create_catalogue_providers_and_coverage.sql
      V3__create_requests_and_private_details.sql
      V4__create_payments_and_connections.sql
      V5__create_messages_support_and_refunds.sql
      V6__create_outbox_contact_audit_and_idempotency.sql
      V7__seed_categories_and_question_schemas.sql
  src/test/resources/application-test.yml
  src/test/java/com/originlabs/servicehub/
    PostgresIntegrationTest.java
    auth/AuthSecurityTest.java
    providers/PublicProviderPrivacyTest.java
    requests/RequestFlowIntegrationTest.java
    requests/RequestAuthorizationTest.java
    payments/PaymentWebhookIntegrationTest.java
    payments/ConcurrentPaymentConfirmationTest.java
    messaging/MessageAuthorizationTest.java
    support/RefundWorkflowTest.java
    contact/ContactDeliveryTest.java
```

`ProviderPaymentGateway.java`, `ProviderWebhookVerifier.java` and `StorageAdapter.java` are adapter names for now. Rename them to the actual vendors when selected. `compose.yaml` initially starts local PostgreSQL only, with credentials taken from a local untracked environment file. Docker/Testcontainers require a working container runtime.

### Responsibilities that matter

| File / layer | Responsibility |
| --- | --- |
| `SecurityConfig.java` | Security filter chain, JSON 401/403, session authentication, CSRF, password encoder and method security |
| `CurrentUser.java` | Obtain account identity from authenticated principal; never from a trusted request-body user ID |
| `RequestAccessPolicy.java` | Request ownership, provider-account ownership and confirmed-connection checks; shared by contacts, messages and request reads |
| `CategoryQuestionValidator.java` | Validate answers against the selected category's versioned question schema |
| `RequestMapper.java` | Explicit allowlisted customer, locked provider and connected responses |
| `RequestPreviewSanitizer.java` | Produce safe preview text; flag contact-bearing free text for review rather than blindly sending it |
| `PricingService.java` | Read server-owned fee configuration and snapshot amount/currency in an order |
| `PaymentConfirmationService.java` | Transactional, exactly-once database grant after verified payment evidence |
| `ConnectionService.java` | Read connection rights; creation only through payment confirmation, never a customer command |
| `PaymentGateway.java` / `WebhookVerifier.java` | Vendor-neutral integration interfaces; HTTP/signature details belong in adapters |
| `RefundService.java` | Authorized support decisions, refund initiation and auditable status; no invented successful refunds |
| `OutboxDispatcher.java` | Retry real delivery after database commit without losing messages when the provider is unavailable |
| `ApiExceptionHandler.java` | Consistent ProblemDetail errors without stack traces, SQL or sensitive payloads |

Keep controllers thin. A controller must not call repositories directly to bypass a service permission check. Avoid generic base controllers or a giant `MarketplaceService` that owns everything.

## 4. Database model

Use UUID primary keys, foreign keys, UTC timestamps and database constraints. IDs are identifiers, not access permissions. Use `@Version` for edited aggregates; use transactional row locks for critical payment/state transitions. Never rely on an in-memory Java lock across deployed instances.

| Table | Important fields and constraints |
| --- | --- |
| `user_accounts`, `user_roles` | Normalized unique email, password hash, account status; roles assigned by server policy |
| Spring Session JDBC tables | Session storage using the schema supplied with the chosen library version, applied through V1; no automatic production schema creation |
| `account_tokens` | Hashed single-use verification/reset token, purpose, expiry, consumed timestamp |
| `categories` | Stable slug, group, question schema/version; preserve all existing marketplace categories |
| `provider_profiles` | Owner account FK, public description, publication status; private phone/email stored separately from public DTOs |
| `provider_service_listings`, `provider_coverage` | Category, indicative price/type; state/FCT, town/area, coordinates and service radius where applicable |
| `provider_work_images` | Provider FK, storage object key, MIME/size, moderation status; never a user-controlled arbitrary URL |
| `service_requests` | Customer/provider/listing FKs, category/schema version, safe summary, answers JSONB, neighbourhood, date, optional budget, request status, separate job status |
| `request_private_details` | Unique request FK, customer name/phone/email and exact address; excluded from locked query projections |
| `provider_responses` | Unique request FK, responding provider, available/declined, timestamp |
| `payment_orders` | Unique request FK, customer FK, amount in minor units, currency, order status, unique gateway reference when present |
| `payment_webhook_events` | Unique vendor + event identifier; verified event type, digest, handling status and order association |
| `payment_transactions` | Unique vendor + transaction identifier, order FK, verified captured amount/currency and timestamp |
| `request_connections` | Unique request FK, matching customer/provider FKs, verified payment FK, granted timestamp, communication-enabled flag |
| `request_messages` | Request FK, authenticated sender FK, plain text, timestamp; indexed request/time; optional scoped client-message key for retries |
| `support_cases`, `refunds` | Request/payment, reason/evidence, review outcome, refund amount/status, unique external refund identifier |
| `contact_submissions`, `outbox_events` | Validated contact submission and actual delivery state; outbox attempts/retry timing/deduplication key |
| `audit_events`, `idempotency_records` | Actor/action/resource/time; unique actor + operation + key, payload hash, result reference and expiry |

Add `payment_transactions` in V4 and `provider_responses` in V3. For privacy, reading a locked request should use a projection/query that does not load `request_private_details`. Do not serialize entities with relationships and hope JSON annotations hide everything.

Use integer money: the illustrative **NGN 1,000 = 100,000 kobo**. Store it as a `long`/BIGINT with currency `NGN`; avoid `double` for financial calculations. Existing frontend service budgets are naira: convert deliberately at the API boundary. A service budget is independent of the connection fee. Limit any cumulative refund to the verified captured amount with a locked payment row.

Commit migrations; never edit an applied production migration. Add a new migration instead. Use indexes for provider publication/category/location, customer/request date, provider/request status and message history. Start with state/town filtering; add geospatial indexes/PostGIS when implementing genuine radius queries. Never advertise nearest-distance accuracy from string matching.

## 5. State model and API

Request states match the frontend: `pending`, `available`, `declined`, `connected`, `cancelled`, `refund_required`, `refunded`. Job fulfilment is a separate field: `not_agreed`, `accepted`, `in_progress`, `completed`. Availability never sets `accepted`.

```mermaid
stateDiagram-v2
  [*] --> pending: Free customer request
  pending --> available: Provider available to discuss
  pending --> declined: Provider declines
  pending --> cancelled: Customer cancels
  available --> cancelled: Customer cancels before confirmation
  available --> connected: Server verifies connection fee
  connected --> refund_required: Non-engagement support case
  refund_required --> connected: Reviewed case resolved without refund
  refund_required --> refunded: Refund verified by provider
```

Payment orders separately track `created`, `checkout_pending`, `processing`, `confirmed`, `failed`, `refund_pending`, `refunded`. Store unsuccessful attempts without creating a second successful business order. Payment can be confirmed while a cancelled request requires a refund; do not force such a request into `connected`. Historical frontend `archived` records require an explicit migration policy; never charge them retroactively.

All routes use `/api/v1`. Use pagination with capped page size. Return 401 for no login, 403 for prohibited actions, 404 for an unknown/non-visible resource where revealing its existence is inappropriate, 409 for conflicting state and 400 for invalid input.

| Endpoint | Access and behaviour |
| --- | --- |
| `GET /auth/csrf` | Issue CSRF token for SPA; refresh it after login/logout |
| `POST /auth/register`, `/auth/login`, `/auth/logout` | CSRF protected; server controls roles; logout invalidates session |
| `GET /me` | Authenticated account only |
| `POST /auth/password-reset`, `/auth/reset-password` | Rate limited, generic replies, single-use tokens; actual delivery integration needed |
| `GET /categories`, `/providers`, `/providers/{id}` | Public published catalogue; no private provider contact |
| `POST /providers`; `PATCH /providers/{id}`; `POST /providers/{id}/publication` | Provider creation/update/publication policy; authenticated owner only |
| `GET /me/provider` | Owner-only profile/private management DTO |
| `POST /work-images`; `GET/DELETE /work-images/{imageId}` | Owner-only validated images |
| `POST /requests` | Customer; free, validated category answers and eligible provider/listing |
| `GET /requests`; `GET /requests/{id}` | Customer's own history/detail only |
| `GET /providers/{id}/requests` | Owning provider account; safe locked DTO or authorized connected DTO |
| `POST /requests/{id}/provider-response` | Assigned provider only; `available` or `declined`; free |
| `POST /requests/{id}/cancel` | Owning customer; only allowed pre-connection states |
| `PATCH /requests/{id}/job-status` | Assigned provider, connection already confirmed; legal job transitions |
| `GET /connection-fee` | Public illustrative/current server pricing and clear fee meaning |
| `POST /requests/{id}/payment-checkout` | Owning customer; available, eligible and unpaid; idempotency key required |
| `GET /requests/{id}/connection` | Owning customer; safe confirmation status, no gateway secrets |
| `POST /payments/webhook` | No user session required; verified raw-body signature and payment evidence required |
| `GET /requests/{id}/contact` | Matching participant and confirmed, enabled connection only |
| `GET /requests/{id}/messages`; `POST /requests/{id}/messages` | Same connection permission on every read/send |
| `POST /requests/{id}/support`; `GET /support/{caseId}` | Paid customer creates own case; participants get appropriate case visibility |
| `GET /admin/support`; `POST /admin/support/{id}/refund` | Authorized support/admin; audited decisions, MFA for privileged access |
| `POST /contact` | Validated, rate-limited; acknowledge durable receipt separately from delivery |
| `GET /locations/states`; `POST /locations/reverse-geocode` | Nigeria locations; permitted coordinates; protect geocoder credentials |

For refunds, set `communicationEnabled=false` when a refund is verified; retain prior messages for authorized support/audit according to retention policy. Once contacts have been revealed, you cannot retract knowledge of them. Explain this limitation; do not promise that refunding erases an introduction. While a dispute is under review, decide and document whether participant messaging remains available.

### Locked versus connected responses

`LockedProviderRequestResponse` includes opaque request ID, category, safe job summary, validated safe category answers, neighbourhood, schedule, optional budget, status and `communicationAvailable:false`. It excludes customer name, phone, email, exact address, contact-bearing raw text, private attachments and messages. Customer-owned responses include their own submission but a public provider DTO only.

After confirmed payment, `ConnectedRequestResponse` adds confirmation status and `communicationAvailable:true`. Fetch counterpart details through the separately authorized contacts endpoint; do not put them in public search responses. Never include protected information in URLs, logs, HTML data attributes or analytics events.

Free text can contain identity even in category answers. Prefer structured fields, reject or quarantine contact-bearing descriptions and moderate content. Regex alone is not a privacy guarantee. Apply the same review to public provider descriptions, images and external links to prevent bypass communication.

## 6. Security implementation

### Authentication for this browser product

Use Spring Security **server-side sessions** for the initial React marketplace. Store sessions through Spring Session JDBC. This keeps authentication tokens out of localStorage and avoids writing a custom JWT implementation. If mobile clients or external integrations later require OAuth/OIDC, introduce a proper identity-provider/resource-server design separately; do not mix authentication modes casually.

`AuthService` authenticates through Spring's `AuthenticationManager`, applies the session authentication strategy (including session fixation protection), and saves the resulting `SecurityContext` through the configured repository. A custom JSON login controller must explicitly integrate these steps; assigning a thread-local context alone does not establish a persisted login. Never log submitted passwords.

Store passwords using Spring's `DelegatingPasswordEncoder` with an adaptive password hash, tuned for your server. Require verified ownership of contact channels before relying on them. Hash reset tokens, expire them, consume them once, and revoke sessions after a password reset. Never accept `ADMIN` or `SUPPORT` role assignment from registration JSON. One account may act as customer and own a provider profile.

Set session cookies `HttpOnly`, `Secure` in production and `SameSite=Lax`, with a bounded lifetime and explicit logout invalidation. Use an HTTPS-only production origin; local development may use a separate non-Secure cookie profile. Keep CSRF protection enabled for cookie-authenticated mutations, including login/logout and checkout. React sends the CSRF token header and `credentials:'include'`; obtain a fresh token after authentication changes. Follow Spring's SPA-specific CSRF integration rather than just disabling CSRF to fix a 403. [Official CSRF and SPA guidance](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html).

Only the payment webhook path is excluded from browser CSRF checks; signature verification replaces browser authentication for that integration. CSRF exclusion does not make a webhook trusted. Configure exact development/production CORS origins with credentials; never use wildcard credentialed CORS. SameSite is supplementary, not a replacement for CSRF.

### Authorization and privacy

- Enable method security and enforce object ownership in services. Provider role alone never permits reading all provider requests. Resolve the provider's owner account and match it to the principal.
- `RequestAccessPolicy` verifies principal is the request customer or assigned provider owner, then checks persisted verified connection permission for contacts/messages. Repeat on every endpoint invocation.
- Ignore/reject client-supplied customerId, payment amount, paid flag, connection grant, roles and foreign provider ownership. Derive identity and pricing on the server.
- Public endpoints use explicit redacted DTOs. Ban direct email/phone/social/booking links in public profiles; never fetch private customer details for a locked projection.
- Validate payload types, lengths, category options, schedule, service coverage and provider publication. Parameterize queries; whitelist sort fields. Store messages as plain text and render safely.
- Rate-limit login, registration, password recovery, requests, checkout, contacts, chat, support and public contact submissions. Use edge limits plus actor/IP-aware server rules; add shared rate-limit storage when scaling beyond one instance.
- Verify upload file signatures, size/count, ownership and image decodability; remove unnecessary metadata and scan/moderate uploads. Use generated object keys and constrained signed URLs. Never fetch arbitrary caller URLs (SSRF risk).
- Use TLS, private database access, least-privilege database/object-storage credentials, encrypted backups and tested restoration. Keep secrets in deployment secret management, never Git or frontend build variables.
- Limit actuator exposure; public health must not expose details. Protect operational endpoints on a private interface or with operator authentication. Configure security headers/CSP at the serving proxy; allow payment redirects only to selected trusted destinations.
- Audit response changes, verified payments, contact-access decisions, support/refunds and privileged actions without storing raw private payloads or secrets in logs. Define privacy retention/deletion policies for messages, contacts, payment evidence and backups before launch.

## 7. Payment and refund transaction design

The fee buys an introduction only. Submitting, viewing and responding are free. Server configuration initially holds `connection-fee-minor:100000` and `currency:NGN`; this remains illustrative until pricing is decided. Snapshot price in the order so future configuration changes do not rewrite existing orders.

1. `PaymentService` checks authenticated customer ownership, available response, provider/listing eligibility and unpaid state. In a short database transaction, create/reuse the single order for the request and reserve the caller-scoped idempotency key. Same key with a different payload returns conflict.
2. Create/reuse gateway checkout using the vendor's documented idempotency mechanism or stable order reference. Do network calls outside a held database row lock. Persist outcome in a new transaction. Recover ambiguous timeouts by querying the gateway before creating another payment attempt. Block simultaneous payable checkouts for the same request.
3. A checkout redirect or frontend success flag cannot grant access. The frontend polls the authorized payment-status endpoint and displays confirmation only after backend verification.
4. `WebhookVerifier` verifies signature over the original bytes using the selected vendor's rules and secrets. Reject incorrect environment, merchant, order, amount, currency or non-successful payment evidence; apply replay protections supported by the vendor. Verify remotely when the provider's integration requires it.
5. `PaymentConfirmationService` starts one transaction, deduplicates verified events/transaction IDs, locks the order and request in a consistent order, rechecks eligibility and creates the unique connection. Mark payment confirmed and record audit/outbox events in the same commit. Granting access never creates job acceptance.
6. Duplicate/out-of-order events return an appropriate acknowledgement after safe handling; they cannot create another grant. Genuine extra captures are financial exceptions requiring reconciliation/refund, not extra connections. Gateway charging behaviour also needs idempotency; a database unique constraint cannot undo an external duplicate charge.
7. If payment arrives after cancellation or provider disqualification, record payment evidence and open the support/refund workflow instead of granting a connection. `PaymentReconciliationJob` handles missed webhooks and ambiguous orders through verified server-to-server evidence.

Use PostgreSQL unique constraints for order/request, connection/request, vendor/event and vendor/transaction, plus transaction locks and bounded retries for contention. Persistence errors roll back the entire grant. Don't swallow constraint violations inside a broken transaction; resolve retries through a new transaction. Delivery failures must not roll back a valid payment: the outbox retries after commit.

For non-engagement, create a support case, notify actual staff, record evidence and review the disclosed policy. `RefundService` checks staff authority, verified captured amount and prior refunds before starting an idempotent refund through the gateway. Mark processing/failure honestly. Set `refunded` only on verified completion/reconciliation. Do not implement a fake automatic refund or silently retain a failed-introduction fee. Define cancellation, duplicates, invalid requests and unavailable contact policies before taking real money.

There must be **no public production simulation endpoint**. Keep hackathon simulation in the current frontend until the real gateway is ready. If a backend test adapter is later necessary, isolate it behind an explicitly non-production profile, authenticated development access and a production startup check that rejects it.

## 8. Configuration and local execution

Put non-secret defaults in `application.yml`:

```yaml
spring:
  jpa:
    open-in-view: false
    hibernate:
      ddl-auto: validate
  flyway:
    enabled: true
  session:
    jdbc:
      initialize-schema: never
server:
  servlet:
    session:
      timeout: 30m
      cookie:
        http-only: true
        same-site: lax
marketplace:
  connection-fee-minor: 100000
  currency: NGN
management:
  endpoints:
    web:
      exposure:
        include: health
  endpoint:
    health:
      show-details: never
```

Set datasource URL/user/password from environment variables in the local/prod profiles. Set `server.servlet.session.cookie.secure:true` in production. Configure trusted proxy forwarding carefully and use authenticated/private readiness endpoints for operators. Bind pricing settings through validated `MarketplaceProperties`; reject invalid/non-positive fees at startup. Production must fail startup if required secrets/integration settings are missing.

`.env.example` should list placeholders for `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `FRONTEND_ORIGIN`, payment secret/webhook secret/environment, storage bucket/credentials and actual delivery credentials. Do not commit real values. Spring Boot does not automatically load arbitrary `.env` files: export variables through your shell, IDE run configuration or deployment platform. Docker Compose can read its environment file separately.

After generating and implementing the initial project, run from `backend/`:

```powershell
docker compose up -d postgres
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```

Use port 8080 for the backend and the existing Vite port for React. Replace local persistence functions behind `src/services/api.js` with HTTP calls incrementally. Preserve the method-level UI contract; change the simulation to actual checkout only when verification is working. Do not deploy frontend actor selectors as login.

## 9. Nigeria locations and contact delivery

Seed all 36 states and FCT, retaining existing service categories and request question schemas. Store neighbourhood separately from private exact address. Support provider coverage changes and travelling customers: request location belongs to that request, not an immutable account location.

The frontend currently demonstrates “Use my location” with a sample location. For production, request browser permission, send coordinates only after consent, reverse-geocode through a selected real integration and let the user confirm the result. Provide manual entry when permission is denied or location is inaccurate. Do not expose precise coordinates in public or locked DTOs. Never claim GPS is already implemented.

The current Contact page saves browser drafts and does not send them to the team. `ContactService` should persist a validated submission and enqueue delivery to the actual configured team destination. A successful HTTP acknowledgement may say “Received” after durable storage; “Delivered” requires real delivery evidence. Support notifications need the same honest distinction.

## 10. Implementation order and acceptance tests

1. **Foundation:** generate backend project, PostgreSQL Compose, profiles, Flyway V1, `SecurityConfig`, accounts/auth/CSRF and exception handling. Confirm session fixation protection, logout, reset-token expiry and cross-origin rules.
2. **Catalogue/providers:** V2/V7, preserve broad categories, public redacted search/profiles, onboarding, owner workspace, service listings, location coverage and work images. Test private drafts and cross-provider editing denial.
3. **Free requests:** V3, category schemas, customer history, safe provider projections, free availability/decline and cancellation. Test tutoring, repairs and catering; no customer identity/contact appears in locked responses.
4. **Connection payment:** V4, central pricing, checkout, vendor integration, signature verification, transaction/idempotency and reconciliation. Test duplicate/concurrent events and rollback against PostgreSQL before exposing contacts.
5. **Connected communication:** V5, gated contacts/messages, separate job agreement/progress. Test two customers/two providers: only the paid pair sees their conversation; refreshing causes no new order/grant.
6. **Support/delivery:** V5/V6, support review, real idempotent refunds, contact delivery, outbox, audit and retention. Test failed refund and non-engagement; never show refunded on an unverified attempt.
7. **Production gate:** rate limits, upload review, secrets/TLS, operator security, backup restoration and realistic permission/payment integration tests. Remove every production mock path and verify frontend uses authenticated API access.

Essential tests named in the structure should cover: request creation without payment; category validation; available response without acceptance; declined/cancelled checkout rejection; contact/message denial before payment; incorrect webhook signature/amount/currency/merchant; duplicate and concurrent confirmations; cancellation racing payment; other-account access denial; refresh persistence; duplicate checkout recovery; payment grant rollback; actual support/refund transitions and honest Contact acknowledgement. No provider balance or provider-paid request action belongs in this architecture.

Deliver the first four stages before calling the connection model secure. The existing frontend remains a demonstration until server authentication, redacted responses, payment verification and endpoint authorization are implemented and tested.
