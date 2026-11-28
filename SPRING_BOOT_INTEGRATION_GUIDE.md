# Connect Service Hub to Spring Boot — start here

This guide is for the backend developers and the person replacing the frontend mock services. It includes prompts you can paste into ChatGPT. **The backend connection described here is not implemented yet.** The current app stores demo accounts and marketplace data in the browser.

## 1. What you are building

React already displays registration/login, search, provider profiles, onboarding, customer requests, provider responses and a simulated connection fee. Spring Boot must become the authority for accounts, ownership, database records and payment confirmation.

The business flow is:

**Free customer request → free provider availability response → customer chooses the disclosed connection fee → server verifies payment → both parties can communicate.**

Declining costs nothing. Availability does not accept the job. The final service price is agreed separately. The illustrative connection fee is NGN 1,000; it is not validated pricing or payment for the service itself.

Start with **accounts and login**, then connect provider search and requests. Build payment verification after those work. Do not try to generate the whole backend in one ChatGPT message.

## 2. What to send to your backend team or ChatGPT

Share this guide first, followed by:

- [BACKEND_HANDOFF.md](BACKEND_HANDOFF.md): business rules, privacy, states and endpoint contract.
- [BACKEND_ARCHITECTURE.md](BACKEND_ARCHITECTURE.md): dependencies, exact Java package/file tree, tables and implementation order.
- `src/services/auth.js` and `src/context/AuthContext.jsx`: existing browser account/session behaviour.
- `src/services/api.js`: existing marketplace service functions and DTOs.
- `src/data/categories.js`, `src/data/locations.js`, `src/data/demoData.js`: categories/questions, Nigeria locations and fictional examples.
- Relevant React pages for the stage being connected, plus `tests/connections.test.mjs` and `tests/browser-flow.mjs`.

ChatGPT cannot inspect files you have not uploaded or pasted. When using a separate backend repository, supply its current `pom.xml`, configuration and Java files too. Do not share real database passwords, payment keys, customer details or session cookies.

## 3. Responsibilities

| Backend developer implements | Frontend integration developer changes |
| --- | --- |
| Spring Boot project, PostgreSQL and Flyway migrations | HTTP helper and Vite development proxy |
| Registration, password hashing, sessions, CSRF and `/me` | Replace browser auth operations; bootstrap account state from `/me` |
| Provider search, profiles and owner-only workspace | Map API DTOs to existing component fields |
| Free requests, safe previews and provider responses | Replace local request reads/writes with HTTP calls |
| Checkout, signed webhook verification and confirmed connection | Replace Simulate payment with actual checkout/status UI when ready |
| Authorized contacts, messages, support and refunds | Refresh relevant pages after mutations; honest delivery/payment copy |
| Validation, rate limits, tests and deployment security | Browser journey tests against actual backend accounts |

Creating endpoints alone does not connect React. Someone must replace the mock service implementations. Keep the existing pages and function names where practical, but adjust shared auth initialization, async logout and payment UI as described below.

## 4. Set up and prove the first connection

Use the Java 21 / Maven / Spring Boot / PostgreSQL stack and dependencies in the architecture document. Create the backend in `backend/` or a separate repository. Generate the Maven wrapper with Spring Initializr. Configure local database credentials through untracked environment/run configuration; create schemas with Flyway, not Hibernate `ddl-auto:update`.

Run Spring Boot on port **8080**. Run React on **5173**, or **5174** if that port is already occupied. Use the same browser hostname throughout, preferably `127.0.0.1` locally. Do not switch between it and `localhost` during cookie tests.

The frontend's `vite.config.js` currently has no API proxy. The frontend developer should merge this configuration when enabling API mode:

```js
import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api': { target: 'http://127.0.0.1:8080', changeOrigin: true },
    },
  },
})
```

Restart Vite after changing configuration. React then calls relative URLs such as `/api/v1/me`, and Vite forwards them to Spring Boot. The proxy does not implement authentication. It is development-only; production needs an HTTPS reverse proxy routing `/api` to Spring Boot. [Vite proxy documentation](https://vite.dev/config/server-options.html#server-proxy).

First acceptance check: open React, request `/api/v1/auth/csrf` through the browser's Network panel and confirm Spring Boot returns JSON. Request `/api/v1/me` while signed out and confirm a JSON 401, not an HTML login page. This proves routing before you debug registration.

If calling port 8080 directly instead, allow the exact frontend origin in Spring CORS with credentials. A wildcard origin is incompatible with credentialed requests. Never expose secrets in `VITE_` variables; those values are public frontend configuration.

## 5. Connect accounts first

Use the following fixed contract. IDs shown below are placeholders; real IDs come from the database.

| Endpoint | Input | Result |
| --- | --- | --- |
| `GET /api/v1/auth/csrf` | None | 200 `{ token, headerName }` for the configured CSRF handler |
| `POST /api/v1/auth/register` | `{ fullName, email, password, confirmation, intent }` | 201 safe account JSON; do not log the user in automatically |
| `POST /api/v1/auth/login` | `{ email, password }` | 200 safe account JSON and session cookie |
| `GET /api/v1/me` | Session cookie | 200 safe account JSON, or 401 when unauthenticated |
| `POST /api/v1/auth/logout` | Session cookie + CSRF header | 204; invalidate session and clear cookie |

Safe account JSON:

```json
{ "id": "account-uuid", "fullName": "Maxwell Obi", "email": "maxwell@example.com", "intent": "customer" }
```

`intent` is `customer` or `provider`, an initial onboarding preference. The same account can later do both. It must not grant access to another provider. Normalize email and enforce database uniqueness. Store an adaptive password hash on the server; never return password/hash/salt. Use a generic incorrect-login error. Rate-limit sensitive authentication endpoints.

Configure Spring Security server-side sessions. A custom JSON login must apply the session authentication strategy/session fixation protection and save the SecurityContext; validating a password alone does not establish a session. Protect cookie-authenticated mutations with CSRF, including registration/login/logout. The CSRF endpoint should return the actual token/header expected by your configured handler. Refresh the frontend token after login/logout. Use production Secure/HttpOnly/SameSite session cookies. [Session persistence documentation](https://docs.spring.io/spring-security/reference/servlet/authentication/session-management.html), [CSRF guidance](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html).

### Frontend changes for real sessions

1. Create `src/services/http.js` for JSON calls, `credentials:'include'`, CSRF headers, status/error parsing and 204 handling. Keep the CSRF value in memory and retrieve it before mutations. Don't blindly replay POST requests after an error.
2. Replace `register` and `login` in `src/services/auth.js` with endpoint calls. Browser PBKDF2/account persistence belongs only in the mock implementation; send the entered password over HTTPS to the real backend without logging it.
3. Keep `getCurrentUser()` as a safe in-memory cache if convenient, and add an async `initializeAuth()` that calls `/me`. Its signed-out 401 is normal; a network/server failure must display retry feedback rather than pretend login succeeded or fall back to demo data.
4. Update `AuthContext` to bootstrap asynchronously and expose `loading`. `RequireAuth` must wait for bootstrap before redirecting. Synchronize the safe user cache after login, logout and session-expiry responses. Do not resurrect a session from localStorage/sessionStorage.
5. Make context `logout` async, await the server response in `SiteLayout`, then clear cached account/private state and return home. If logout fails, show retry feedback; do not claim the server session was invalidated. The current synchronous browser logout needs this small integration change.
6. Preserve the existing registration → Login confirmation and intended-route state. Provider first login checks `getOwnedProvider()`; a missing profile maps to `null`, then onboarding opens.

**Milestone:** Maxwell registers, logs in, sees “Hi, Maxwell”, refreshes successfully, then logs out and cannot reopen protected routes. Finish this before implementing payments.

## 6. Map marketplace functions to endpoints

Use the route names in **BACKEND_HANDOFF.md as the canonical contract**. Do not implement a second spelling of the same payment/contact endpoint from an older example. Add the catalogue/workspace routes below to that contract.

| Existing frontend function | Spring Boot endpoint / adapter behaviour |
| --- | --- |
| `getProviders(filters)` | `GET /api/v1/providers` with category/group/query/state/area/price/availability/sort filters |
| `getProvider(id)` | `GET /api/v1/providers/{id}`; published public DTO |
| `getProvider(id, {includeUnpublished:true})` | Owner-authorized draft preview; never trust the flag without a session ownership check |
| `getOwnedProvider()` | `GET /api/v1/me/provider`; owned workspace DTO, or 404 mapped to `null` |
| `createProvider(profile)` | `POST /api/v1/providers`; derive owner from session |
| `updateProvider(id, changes)` | `PATCH /api/v1/providers/{id}`; owner only |
| `publishProvider(id, published)` | `POST /api/v1/providers/{id}/publication` with `{ published }` |
| `saveWorkImage(file)` | Authenticated `POST /api/v1/work-images`, multipart; return opaque image ID, retain uploader ownership |
| `getWorkImageUrl(id)` | `GET /api/v1/work-images/{id}` or metadata URL endpoint; public published image or authorized owner |
| `deleteWorkImage(id)` | `DELETE /api/v1/work-images/{id}`; owner only |
| `releaseWorkImageUrl(url)` | Frontend-only blob URL cleanup if still using blob downloads; not an API endpoint |
| `createBooking(payload)` | `POST /api/v1/requests`; free; service ID and validated answers; session customer |
| `getBookings()` | `GET /api/v1/requests`; only current customer's history |
| `getBooking(id)` | `GET /api/v1/requests/{id}`; authorized role-specific DTO |
| `getProviderRequests(providerId)` | `GET /api/v1/providers/{providerId}/requests`; provider owner only |
| `respondToRequest(providerId,id,response)` | `POST /api/v1/requests/{id}/provider-response` with `{ response: "available" }` or `declined`; derive provider authority from session |
| `updateBookingStatus(id,'cancelled')` | `POST /api/v1/requests/{id}/cancel` |
| `updateBookingStatus(id,jobStatus,{providerId})` | `PATCH /api/v1/requests/{id}/job-status` with `{ jobStatus }`; assigned provider and confirmed connection |
| `getConnectionFee()` | Fetch `GET /api/v1/connection-fee`; initialize a cache or adapt call sites to await pricing |
| `getRequestContact(id,actor)` | `GET /api/v1/requests/{id}/contact`; session determines permitted counterpart, not client `actor` |
| `getRequestMessages(id,actor)` | `GET /api/v1/requests/{id}/messages`; authorized paid participants |
| `sendRequestMessage(id,actor,text)` | `POST /api/v1/requests/{id}/messages` with `{ body:text }`; authenticated sender |
| `requestConnectionRefund(id,reason)` | `POST /api/v1/requests/{id}/support` with `{ reason }`; creates real review case, not automatic refund |
| `submitContactMessage(values)` | `POST /api/v1/contact`; acknowledge durable receipt separately from delivery |

`getCustomerId()` may return the cached `/me` ID for UI use, but it is never server authorization. Do not implement `redactContactText()` as your backend security boundary: return safe projections and validate/moderate contact-bearing text on the server.

For list APIs, agree on `{ items, page, pageSize, total }`. Existing functions return arrays, so adapters unwrap `items`. Add pagination UI or deliberately fetch capped pages; returning just page one silently loses existing booking history. Publish this schema and filter names in `backend/openapi.yaml` or equivalent API documentation before frontend mapping.

### Important existing field differences

- The current booking submission sends `service` as a display name. The real request should send `serviceId`. Update that submission or resolve the ID from the selected provider's services in the adapter; do not trust client-supplied service price/category ownership.
- Preserve `answers` for category-specific questions. The server validates them using the relevant schema/version from `src/data/categories.js`.
- Existing public profiles use `name`, `category`, `categories`, `state`, `area`, `baseArea`, `serviceAreas`, `services`, `work`, `availability`, `startingPrice`, `published` and optional review fields. Map entity names to these DTO fields rather than changing every component. Existing service `price`, budget and displayed fee `amount` are in naira.
- Financial storage uses integer minor units: NGN 1,000 is 100,000 kobo. Define a DTO conversion deliberately; otherwise the frontend may display a fee 100 times too large. Include currency. Server-owned pricing must not fall back silently to stale local configuration.
- Request views expect `status`, separate `jobStatus`, `connection`, `connectionFee` and `communicationAvailable`. Production confirmation uses a verified state such as `confirmed`, not `simulated_confirmed`; permissions derive from database payment evidence.
- Mutation adapters must update/invalidate UI state. The current mock emits `service-hub-requests-changed`; preserve that event or use explicit refetch/cache invalidation. Browser `storage` events do not report changes made on the server. Provider/customer views need polling, refetch-on-focus or another real update mechanism.
- Do not automatically import browser accounts, password hashes or unowned mock history into real accounts. Any data migration needs explicit validated ownership and a separate plan.

## 7. Connect free requests before payment

Use a real registered provider account and a real customer account in your development database. A provider creates/publishes a listing; the customer sends a request to that listing. Never use a client provider-selector value to grant backend ownership.

For a locked provider request, return category, neighbourhood, preferred date, optional budget and safe job answers/summary. Omit customer identity, phone, email, exact address and private attachments/messages. The customer may see their own request details, but only public provider information until payment.

State transitions are `pending → available` or `declined`, with eligible pre-payment cancellation. Only the assigned provider can respond; repeated identical responses should be safe. An available response never changes `jobStatus` to accepted.

**Milestone:** customer sees their free request; assigned provider sees a safe preview and responds for free; customer sees availability; another customer/provider cannot read or change the record. Test with two separate browser profiles, not only the demo actor screen.

## 8. Connect payment and communication

The frontend currently calls `simulateConnectionPayment()`. **Do not implement a production endpoint that accepts a paid flag.** Introduce an actual checkout operation through the service layer:

1. Customer chooses to continue after availability. Call `POST /api/v1/requests/{id}/payment-checkout` with a caller-scoped `Idempotency-Key` reused for retries of that operation.
2. Backend checks customer ownership, availability, eligibility and server pricing; creates/reuses a payment order and returns a real vendor checkout URL. Keep gateway secrets on the server.
3. Browser follows the validated checkout destination. The return URL contains an opaque request/order identifier, not contact data or proof of payment.
4. Gateway calls `POST /api/v1/payments/webhook`. Backend validates original-body signature and verified transaction status, amount, currency, merchant, environment and order association.
5. In one database transaction, record verified payment and grant the unique request connection. Deduplicate events and transactions, lock critical rows, handle late payments/cancellation and reconcile uncertain outcomes. External checkout/refund calls also need vendor idempotency.
6. Browser queries `GET /api/v1/requests/{id}/connection` until confirmed, failed or still pending with retry feedback. Redirect success alone never unlocks communication.
7. Both parties fetch authorized contacts/messages. Every read/send checks session, participation and enabled confirmed connection. Preserve the distinction between introduction and job agreement.

Update `RequestConnection.jsx` when enabling live payment: replace the simulation action, provide pending/failed confirmation states, and show real status/copy only when verified. Change local-only message/support labels only when actual delivery exists. Keep the prototype simulation available only in explicitly separate mock mode while gateway development continues.

If the provider does not engage, persist a support case, notify real support staff and implement reviewed, auditable refunds. Mark refunded only on verified vendor confirmation. Do not silently keep the fee or create a fake automatic refund.

## 9. What happens to the demo provider workspace?

`/demo-provider` deliberately lets a signed-in user demonstrate a seeded provider's response to their own browser request. Its functions are `getDemoProviders`, `selectDemoProvider` and `leaveDemoProvider`. `resetDemoData` also modifies local prototype records.

These are **not production API contracts**. In API mode, disable the demo selector/reset and demo-only confirmation links, or keep a separately selected mock environment. Do not mix backend customer requests with browser-simulated provider permissions.

To demonstrate Adebayo with the real backend, create an explicitly development-only seeded provider account, associate that account with Adebayo's listing and log into it in a second browser profile. Use the normal owner-authorized provider endpoints. Seed credentials come from local development configuration, never production defaults. Retain all broad service categories and category questions when seeding.

## 10. ChatGPT prompts — copy one stage at a time

Upload the files listed in section 2, then paste this starter prompt:

> I am building the Spring Boot backend for an existing React marketplace called Service Hub. Read the attached integration guide, handoff, architecture and service files before coding. First summarize the actual frontend contract and identify missing information. Keep a modular monolith, Java 21, Maven, PostgreSQL, Flyway and Spring Security server-side sessions. Preserve broad categories and category-specific requests. Customers submit free; providers respond free; only server-verified customer connection-fee payment opens contacts/messages. Use the handoff's endpoint names as canonical. Never implement provider charges or a public mock payment-confirmation endpoint. Implement one stage at a time with exact file paths, runnable code, migrations and meaningful tests. Do not say a test passed unless it was run; give commands I can run where execution is unavailable. Start with project setup and auth only.

After stage one, provide the code ChatGPT generated plus any exact errors. Use these follow-ups:

**Accounts and security**

> Implement `/api/v1/auth/csrf`, register, login, `/api/v1/me` and logout against the attached contract. Include email uniqueness, server password hashing, session fixation protection, persisted SecurityContext, CSRF-protected JSON mutations, JSON 401/403, safe DTOs and account ownership. Registration must not automatically log in. Explain each file briefly. Include integration tests for duplicate registration, invalid login, session refresh, CSRF and logout. Show the frontend auth bootstrap/async logout changes needed; do not replace the design.

**Providers and requests**

> Using the existing backend files I attached, implement public provider search/profiles, owner onboarding/workspace and free category-specific requests. Use session identity, never client ownership IDs. Include locked and connected DTOs, safe answer validation, available/declined responses and customer history. Keep availability separate from job acceptance. Test two customer accounts and two provider accounts, including unpublished drafts and contact privacy. Map each endpoint to the existing React service function.

**Frontend connection**

> Inspect these current React files and the backend endpoint responses. Add the development proxy and an HTTP service with credentials and CSRF. Replace mock auth/API implementations incrementally without changing marketplace layouts. Add `/me` bootstrap/loading, server-aware logout, DTO mapping, serviceId submission and correct pagination. Remove demo actor/reset permissions from API mode. Do not silently fall back to local demo data when the API fails. Keep real payment unavailable until backend verification is implemented. Run or specify the build and browser checks.

**Payments, only after choosing a gateway**

> Our chosen payment provider is [insert actual provider]. Use its official documentation and our current backend files. Implement eligible checkout, original-body webhook verification, expected amount/currency/merchant/environment checks, idempotent orders/events/transactions and atomic connection grants. Handle cancellation races, duplicates and reconciliation; never trust browser confirmation. Include PostgreSQL concurrency/rollback tests. Connect the customer status UI without fake receipts or payment-success claims. The fee is for an introduction, separate from the service price.

**Support and completion**

> Implement authenticated contact/messaging endpoints and a support/refund workflow for provider non-engagement. Use real delivery integration settings, honest received/delivered states, authorized support decisions and vendor-verified refunds. Add ownership, validation, rate limits and audit tests. List remaining simulated pieces and production blockers plainly. Do not invent a team email, gateway secret or automatic refund.

## 11. Troubleshooting and completion checklist

| Symptom | Check first |
| --- | --- |
| API 404 or React HTML returned | Vite proxy restarted, `/api/v1` prefix, backend mapping and running port |
| Login returns 200 but refresh signs out | Cookie set/sent, consistent hostname, persisted SecurityContext/session and `/me` response |
| POST returns 403 | CSRF token/header/handler, renewed token after login; distinguish CSRF from ownership denial |
| CORS error | Exact actual frontend origin, credentials and OPTIONS handling; prefer relative proxy URLs locally |
| Blank provider list/history | DTO envelope, `items` unwrapping, filter names, pagination and account scope |
| Fee shows NGN 100,000 | Kobo-to-naira boundary conversion |
| Provider sees private contacts too early | Locked DTO/query projection and authorization; hiding buttons cannot fix a leaked response |
| Provider response does not appear for customer | Explicit refetch/polling; server changes do not trigger localStorage events |
| Checkout returned but contacts remain locked | Expected until independent server confirmation; inspect verified webhook processing/reconciliation |
| Demo selector cannot access backend requests | Expected: use a real provider-owned development account |

Before calling the integration complete, verify registration/Login confirmation; Maxwell login/greeting; refresh and logout; private history across accounts; provider-owned profile creation/editing; free requests/availability/decline; no unpaid contact or messaging; verified payment exactly once; scoped communication; support/refund progress; public search/categories/onboarding; real contact receipt/delivery; production build. Run backend tests against PostgreSQL and frontend browser tests against actual endpoints.

The existing browser test suite is intentionally mock-mode and clears its isolated browser storage. Add separate API-mode browser tests; the backend flow must use separate authenticated accounts, not the demo provider screen. Passing mock tests does not verify payment security or server access rules.

**First deliverable to ask the team for:** a running Spring Boot application with migrations and the five auth endpoints, proven from React through the proxy. Then move to provider search and free requests.
