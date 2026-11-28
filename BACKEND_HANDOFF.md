
# Service Hub Backend Handoff

This is the replacement contract for `src/services/api.js`. The React prototype uses browser localStorage and IndexedDB. It is not payment security or authentication. The previous backend choice was Spring Boot; the new REST contract is framework-independent and can also be implemented by an Express team. Implement the same JSON shapes and access checks regardless of framework.

## Business model

Customers submit requests for free. Providers join, receive requests, and indicate availability or decline for free. Availability means willingness to discuss, not job acceptance. A customer with an available provider may choose to pay Service Hub a connection fee for that specific introduction. Only a verified successful payment grants both parties access to each other's appropriate contacts and a request-scoped conversation. The illustrative prototype fee is NGN 1,000 in `src/data/marketplaceConfig.js`; it is not validated pricing. In production, pricing and currency must be owned by the server and snapshotted in the payment order, never trusted from the browser.

This fee is not the provider's service fee, a deposit, payment for completed work or a percentage commission. The final service scope, price and timing are agreed separately. No real payments occur in the prototype; `simulateConnectionPayment()` is development-only and must not become a production confirmation endpoint.

## Catalogue and preserved APIs

Keep the full catalogue and category schemas in `src/data/categories.js`: home-repairs (Electrician, Plumber, Cleaner, Carpenter, AC technician, Painter), learning (Maths tutor, English tutor, Coding tutor), food-events (Caterer, Baker, Event decorator, Photographer), personal-care (Makeup artist, Hairstylist, Barber). Keep multi-category provider listings, category-specific service descriptions, pricing types and request answers.

Preserve provider search/profile/draft/create/update/publication routes, work-image upload/delete routes, customer submission/history, and provider-owned profile management. Public profiles must omit email, phone, social handles and external booking/contact links. Moderate free text and uploaded images for bypass contacts; regex filtering in the browser is not sufficient. Authorize owner-only drafts/updates/publication and image deletion. Validate JPG/PNG/WebP signatures and size, and use object storage for binaries. Do not serialize private account entities as public DTOs.

Search accepts service/category/category-group, state/FCT, town/area, maximum indicative price, availability and sorting. Public results include published listings only. Support all 36 states and FCT, plus nationwide permission-based geolocation/reverse geocoding and provider service-radius matching. Distinguish neighbourhood from exact address. Return honest empty results where no eligible providers exist.

## Request state and ownership

Store customerId, providerId, serviceId, validated category answers, private customer contacts/exact address, reviewed non-identifying job summary, preferred schedule/date, budget, response timestamp, connection/payment fields and separate job fulfilment status.

| State | Meaning | Allowed next actions |
| --- | --- | --- |
| `pending` | Submitted, awaiting provider response | Provider `available` or `declined`; customer `cancelled` |
| `available` | Provider available, awaiting customer fee decision | Customer checkout; verified webhook `connected`; customer `cancelled` |
| `declined` | Provider declined | Terminal; no checkout or fee |
| `connected` | Fee verified; communication granted | Discuss job; customer non-engagement support report |
| `cancelled` | Customer cancelled before confirmation | Terminal; no checkout or fee |
| `refund_required` | Paid introduction disputed because provider failed to engage | Support investigation and refund processing |
| `refunded` | Payment-provider refund verified | Show actual refund outcome; never fabricate a refund |

Legacy accepted/in-progress/completed records remain archived history, without retroactive fee collection or an invented payment grant.

Maintain jobStatus separately (`not_agreed`, `accepted`, `in_progress`, `completed`) to preserve fulfilment/history workflows. Job agreement cannot be inferred from availability or payment. Only connected, authorized parties may manage agreement/progress. Define contact/conversation access during support/refund cases explicitly; access already disclosed cannot be revoked retrospectively. The prototype retains conversation access for a previously confirmed introduction while review is pending.

## API endpoints

| Method / route | Actor and purpose |
| --- | --- |
| `POST /api/v1/requests` | Customer: free validated submission with caller-scoped idempotency key |
| `GET /api/v1/requests` | Customer: only their history and connection status |
| `GET /api/v1/requests/:id` | Authorized customer/provider: role-specific response |
| `GET /api/v1/providers/:providerId/requests` | Provider owner: their requests, redacted until payment |
| `POST /api/v1/requests/:id/provider-response` | Owning provider: available or declined, no payment |
| `POST /api/v1/requests/:id/cancel` | Owning customer: cancel an eligible unpaid request |
| `GET /api/v1/connection-fee` | Server-owned current fee/currency/disclosures |
| `POST /api/v1/requests/:id/payment-checkout` | Owning customer, eligible available request: create/reuse server payment order and real checkout URL |
| `POST /api/v1/payments/webhook` | Payment provider: verified event only |
| `GET /api/v1/requests/:id/connection` | Authorized party: server-confirmed payment and connection status |
| `GET /api/v1/requests/:id/contact` | Owning customer or assigned provider, verified connection only |
| `GET/POST /api/v1/requests/:id/messages` | Owning customer or assigned provider, verified connection only |
| `POST /api/v1/requests/:id/support` | Owning paid customer: non-engagement report/refund review |
| `GET /api/v1/requests/:id/support` | Owning parties or authorized support staff: scoped review status |
| `POST /api/v1/contact` | Validated support/contact delivery with spam protection |

Authenticate actors from server sessions/tokens; provider/customer IDs supplied by a client are not proof of ownership. No party may access another request or another provider's/customer's conversation. The demo's `getCustomerId()` and provider selector merely simulate identities. Use consistent validation errors and 403/404/409 responses without revealing protected identities.

## Separate response shapes

Unpaid provider response example:

```json
{
  "id": "request_123",
  "service": "Junior secondary maths lesson",
  "serviceCategory": "Maths tutor",
  "area": "Yaba",
  "state": "Lagos",
  "date": "2026-12-01",
  "budget": 15000,
  "description": "Weekly algebra support",
  "answers": { "subject": "Algebra", "studentLevel": "Junior secondary", "lessonFormat": "Online", "preferredSchedule": "Saturday mornings" },
  "status": "available",
  "connection": { "state": "unpaid" },
  "communicationAvailable": false
}
```

Return an allowlisted DTO, not a full request with hidden UI fields. Omit phone/email/exact address/customer identity, raw contact-bearing text, messages and sensitive attachments. Customer-owned DTOs may include that customer's own submission but only public provider data until payment. Public search never includes private provider account contacts or request contacts. Opaque IDs only in URLs; no phone/email/address in HTML attributes, query strings or logs.

After server confirmation, return `status: connected`, a separately verified payment state/amount/currency/confirmedAt and `communicationAvailable: true`. Contact endpoints return only the counterpart's appropriate contact fields, and messages only the scoped conversation. Do not return raw payment secrets. The prototype uses `simulated_confirmed` and a simulation flag; production must use independently verified states, not accept that flag from a browser.

## Payment verification and idempotency

Checkout creation must verify authentication, request ownership, available provider response, unpaid state, current eligibility and server pricing. Create or reuse one payment order with unique constraints for the request and a caller-scoped idempotency key. Never offer checkout on pending, declined or cancelled requests. Merely viewing or responding causes no payment. A payment redirect does not prove success.

Verify webhook signatures against the original raw body using the real provider's documented method. Validate successful settlement, order/customer/request association, amount/currency, merchant account, environment and transaction identity. Deduplicate provider event IDs and transaction IDs. In one database transaction, persist the verified event/order state and grant the customer-provider request connection exactly once. Repeated checkout actions, retries and duplicate/out-of-order webhooks must not produce a second order, charge or connection grant. Reconcile abandoned orders and late payment events; a payment received after cancellation or loss of eligibility requires support/refund handling rather than silently granting access.

In Spring Boot, use authenticated service-layer authorization, explicit DTOs, transactional persistence and database unique constraints/locking. An annotation or frontend click guard alone does not provide idempotency. If using Express instead, enforce the same transaction and authorization guarantees in the service/repository layer. Neither implementation is present here.

## Support and refunds for provider non-engagement

Define a disclosed engagement window, reminder/escalation policy, evidence/review process and refund eligibility. Let customers report failure to engage after payment; persist a support case linked to the request/payment, set review status, notify actual support staff, and expose progress. Do not silently retain a fee for a failed introduction. Staff should review engagement evidence and initiate eligible refunds through the real provider API. Track refund request, processing, failure and verified completion. Make refunds idempotent and auditable; confirm `refunded` only from reliable provider confirmation/reconciliation. Do not delete original payment records. Define refund behaviour for duplicate/invalid requests, unavailable contacts, cancellation and fraud. The prototype saves a local review request only and has no refund-processing action.

## Validation, privacy and production completion

Validate service/category ownership, schema answer types/options, sensible future dates, guest counts, budgets, address/coverage, contact format, length limits and payloads. Detect duplicate/spam requests. Rate-limit submissions, searches, checkout, provider responses, contact reads, messaging, support reports and the contact form by authenticated actor/IP. Apply permission checks on every contact/message read/send, not just the page that opens them. Restrict CORS to actual frontend origins. Do not log private contact or payment data.

Complete real authentication, database persistence, payment integration and verified webhooks, auditable payment/refund records, message delivery/moderation, geolocation, actual Contact/support delivery and authorization integration tests. Tests must cover free requests/responses, redaction, scope isolation, decline/cancel ineligibility, concurrent payment confirmations, retries/webhooks, rollback and non-engagement refunds. All browser data remains inspectable; frontend hiding and simulated confirmations are not security or evidence of payment.
