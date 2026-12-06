# Service Hub

> **Current state (Dec 2026): 5-service home-services marketplace for Lagos.**
> - Enabled services (`src/data/serviceConfig.js`): Electrician, Plumber, AC technician, Cleaner, Painter. Other categories, including the earlier solar check-up, stay in `src/data/categories.js` but are switched off.
> - Connection fee is on (`connectionFeeEnabled: true` in `src/data/marketplaceConfig.js`): request → artisan "available" (free) → customer pays ₦1,000 (simulated) → phone numbers and chat open.
> - Design: green and white, Plus Jakarta Sans, one stylesheet (`src/styles/app.css`); see DESIGN_PLAN.md.
> - Demo artisans in `src/data/demoData.js` are fictional (labelled "Demo listing", no real contact details, no ratings).
> - The solar version is preserved at the git tag `solar-version` (`git show solar-version`, `git switch --detach solar-version`).
> - Browser test: if port 5173 is busy, run Vite on another port and set `SERVICE_HUB_PREVIEW=http://127.0.0.1:<port>`. Keep the Chrome profile outside the repo (`--user-data-dir=<temp folder>`).

Service Hub by Origin Labs is an existing React/Vite marketplace prototype for local services across Nigeria: home repairs, learning, food and events, beauty and personal care. Search, provider profiles, multi-category onboarding, category-specific requests, booking history and provider listing management are preserved.

## Online demo

The free online demo (Vercel + Render + MongoDB Atlas + Cloudinary, simulated payments) is set up step by step in **[DEPLOYMENT.md](DEPLOYMENT.md)**: accounts, secrets, the 15-minute sleep and the "Waking up the server" notice, GitHub Actions (tests on every push, deploy only when green), live checks (`tests/live-check.mjs`), switching to real Paystack later, Atlas backups and monthly costs. In builds that use the real API, the demo artisan workspace (`/demo-provider`) does not exist.

## Run and verify

`npm install`, then `npm run dev`. Use `npm run build` for the production bundle, `npm run lint` for static checks and `npm test` for the mock connection/access tests.

`tests/browser-flow.mjs` exercises the actual customer/provider UI. It requires Vite on port 5173 and a dedicated Chrome session with remote debugging on port 9224. Use an isolated browser profile because the test clears that profile's localStorage. Screenshots are written under `artifacts/`.

## Real backend auth (VITE_USE_MOCK=false)

Register, login, refresh and logout, artisan search, profiles, onboarding and work photos, free requests (send, reply available/declined, cancel, history) and paying the connection fee (simulated gateway by default, Paystack ready) can use the Spring Boot backend instead of browser storage. After paying, phone numbers, the chat and the job steps come from the server too, and so do support reviews, refunds and Contact us. Staff use the admin area at `/admin` (artisan checks, unpublishing, refunds, messages, weekly "do people pay?" numbers); see `backend/README.md` for creating the first admin safely.

| Mode | How | Accounts |
|---|---|---|
| Mock (default for `npm run dev`) | `npm run dev` | localStorage in this browser; no backend needed |
| Real | `VITE_USE_MOCK=false npm run dev` | Spring Boot sessions in MongoDB, through the Vite `/api` proxy |
| Production build | `npm run build` | **Always the real API** (a deployed site can never quietly run on browser-only data). Only `VITE_USE_MOCK=true npm run build` makes an offline demo build |

Run it on Windows (PowerShell), each in its own terminal:

```powershell
cd backend; docker compose up -d
```
```powershell
cd backend; .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```
```powershell
$env:VITE_USE_MOCK="false"; npm run dev -- --host 127.0.0.1
```

Open http://127.0.0.1:5173 and always use `127.0.0.1`, not `localhost`: cookies belong to one hostname. If port 8080 is already used by another app, start the backend with `$env:PORT="8090"` and Vite with `$env:API_TARGET="http://127.0.0.1:8090"`.

### Check it in the browser (DevTools → Network, filter `api`)

1. **Load the home page.** `GET /api/v1/me` answers **401**. That's normal: you're signed out.
2. **Register.** `GET /api/v1/auth/csrf` (200) runs first, then `POST /api/v1/auth/register` (201). Click the POST and check **Headers → Request Headers**: `X-XSRF-TOKEN` is present. **Payload** shows your details; the **Response** has no password.
3. **Log in.** `POST /api/v1/auth/login` (200). Its **Response Headers** contain `Set-Cookie: SESSION=…; HttpOnly; SameSite=Lax` and a new `XSRF-TOKEN`.
4. **Application → Cookies → http://127.0.0.1:5173.** `SESSION` has HttpOnly ticked, so JavaScript can't read it. **Local Storage** has no session or password.
5. **Refresh on My requests.** `GET /api/v1/me` answers 200 and you stay on the page as "Hi, …".
6. **Log out.** `POST /api/v1/auth/logout` answers **204**, and the `SESSION` cookie disappears. Opening My requests now redirects to Log in.

Automated version of these checks (needs Chrome started with `--remote-debugging-port=9224`): `node tests/real-auth-flow.mjs`.

## Customer-paid introductions

Customers send a detailed request for free. Providers join, receive requests and select **Available to discuss** or **Decline** for free. Availability is not job acceptance or appointment confirmation. Declined/cancelled requests have no payment action. After availability, the customer chooses whether to continue for the clearly disclosed Service Hub connection fee.

The illustrative NGN 1,000 fee is centralized in `src/data/marketplaceConfig.js` and exposed through `getConnectionFee()` in `src/services/api.js`. This amount has not been validated. The fee pays for an introduction, not the provider's service, a job deposit or completed work. The final service price is agreed separately.

**Simulate payment** is the only payment action in this prototype. It creates a local `simulated_confirmed` state; it never takes money, opens a real gateway, generates a transaction reference or issues a receipt. Confirmation is idempotent per customer/provider request and preserves its timestamp after refresh. Neither side gets contact or conversation access until this state exists.

Contacts and request-scoped conversations open after confirmation. Some seeded providers have no phone/email; the UI explains that and offers the local conversation. All messages remain in this browser. No contact information is invented. A provider who fails to engage can be reported through **Get support**. The prototype saves a `refund_required` review request locally, without claiming support delivery or processing a refund. `refunded` is a displayable server state, not an automatic frontend operation.

## Persistence and demo limits

Provider metadata and requests live in localStorage, work images in IndexedDB. Demo accounts are stored in localStorage with per-account random salts and PBKDF2-SHA-256 password derivation (210,000 iterations); plaintext passwords are never persisted. The active account ID lives in sessionStorage and survives refresh in that tab. Browser storage can be inspected or changed, accounts do not transfer to another device, and this is not production authentication or protection for real customer information. The Spring Boot backend must enforce ownership and return redacted responses.

Register at `/register`, choose customer or provider, then log in at `/login`. Either account can later request services or create its own provider profile without another registration. Protected routes retain the intended destination through registration/login. Legacy unowned records remain stored but are not assigned to a newly registered account; seeded provider listings stay publicly browsable and cannot be edited through the personal workspace.

**Demo provider workspace** in the signed-in account menu opens `/demo-provider`. Choose a seeded provider (Adebayo Okafor by default), respond to your request, return to My requests to simulate payment, then return to demonstrate messaging. This explicitly labelled prototype role simulation shows your own requests plus fictional seeded examples, not other registered customers’ requests. Personal provider profiles still enforce ownership; the demo selector cannot edit them. Selection is session-scoped and cleared when leaving the demo workspace or logging out. Never implement this actor simulation as a production authorization shortcut.

Existing request history is retained. Earlier fulfilment statuses are retained as historical records with their job progress, and are not asked to pay a new introduction fee. New requests use the connection flow. **Reset demo** removes local provider profiles/photos and resets simulated connections, conversations and support review states while retaining requests. It does not refund money because no money is collected.

## Locations

The shared location component supports 36 states and Abuja/FCT. **Use my location** (search, booking, artisan onboarding and profile editing) asks the browser for the location, so the person sees the browser's permission prompt, and fills in the **nearest Lagos area** from the area centres in `src/data/locations.js` (`nearestLagosArea`, approximate to 1–2 km). There is no fake default: if permission is refused, the location can't be found, or the person is more than 25 km from every Lagos area (outside Lagos), nothing is filled in and they type their area. Only the area name is kept; the coordinates are never saved, put in the URL or sent to the server. Geolocation needs HTTPS (or localhost). Search still matches by area name, not by distance.

## Terms and Privacy (DRAFTS)

`/terms` and `/privacy` (`src/pages/LegalPages.jsx`) are **draft templates, not in force and not legal advice**. They describe what the app really collects (name, phone, email, job address, request details, messages, payments, artisan profiles and checks, reviews, cookies and IP for security) and how long it is kept, so that a **Nigerian lawyer can review them against the Nigeria Data Protection Act 2023** (and NDPC regulations, consumer protection law, etc.) and finalise them. Every page shows a DRAFT banner, is marked `noindex`, has [placeholders] for company details and "For counsel" notes on open questions (lawful bases, NDPC registration and DPO, cross-border hosting, retention periods, breach notification, refund rules, liability). Sign-up says they are drafts under review rather than asking people to accept them. Remove the banner only after the lawyer has signed off.

## Contact us

No real team email, phone, office address or delivery integration was found in the project. `/contact` is a validated development-only form. It saves to localStorage under `service-hub-contact-drafts` and explicitly says the message was **not sent to the team**. The footer's Contact us link works. Support links include only an opaque request ID. The backend team must add authenticated support/contact endpoints, spam controls, delivery to the actual team and a real acknowledgement before changing this copy. No legal-page links are fabricated.

See [BACKEND_HANDOFF.md](BACKEND_HANDOFF.md) for the payment, access, refund and messaging contracts, and [BACKEND_ARCHITECTURE.md](BACKEND_ARCHITECTURE.md) for the Spring Boot implementation blueprint, dependencies and exact file structure. There is no real payment gateway or secured backend in this frontend project.

## Connecting the Spring Boot backend

Start with [SPRING_BOOT_INTEGRATION_GUIDE.md](SPRING_BOOT_INTEGRATION_GUIDE.md). It explains what the backend and frontend developers each need to implement, local ports/proxy, auth bootstrap and cookies/CSRF, service-to-endpoint mappings, data conversions, payment verification, demo-mode boundaries, checks and copyable ChatGPT prompts. Share it with the backend team alongside the handoff, architecture and current service/data files. The API connection is not implemented yet.
