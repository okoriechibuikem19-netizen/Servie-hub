# Putting Service Hub online (free demo, simulated payments)

This is the step-by-step guide for the free online demo. **No real money moves**: payments stay in demo mode (or Paystack *test* mode). The server refuses to start if a live Paystack key is set.

```
 Browser ──https──▶ Vercel (React app)  ──/api/*──▶ Render (Spring Boot, Docker) ──▶ MongoDB Atlas (data)
          one site: cookies + CSRF       rewrite                                  └──▶ Cloudinary (work photos)
          work exactly as on your PC                                              └──▶ Brevo (emails, port 2525)
 GitHub: every push runs all tests; only a green main branch is deployed.
```

Everything below uses free plans. Prices and limits were checked on 6 December 2026; they change, so glance at each provider's pricing page.

| Service | What it does here | Free plan limits that matter |
|---|---|---|
| **Render** (web service) | Runs the backend in Docker | 512 MB RAM, 0.1 CPU. **Sleeps after 15 minutes without visitors; waking takes about a minute.** 750 free hours a month per workspace. Disk is wiped on every restart, redeploy or sleep. **Outgoing SMTP ports 25, 465 and 587 are blocked.** |
| **MongoDB Atlas** (Free cluster, "M0") | The database | 512 MB of data, shared hardware, **no automatic backups** (we back up ourselves, see part C) |
| **Cloudinary** | Work photos | 25 credits a month (see below) |
| **Vercel** (Hobby) | The website, and forwarding `/api` to Render | Hobby is for **personal, non-commercial** use: fine for a demo; a business needs Pro or Netlify (see the end) |
| **Brevo** | Sending emails (confirm email, reset password, notifications) | 300 emails a day, SMTP on port **2525** |
| **GitHub** | Code, tests, deploys | GitHub Actions minutes are free for public repos and 2,000 min/month for private ones |

### Cloudinary's free plan (checked 6 Dec 2026)

- **25 credits per month** (a rolling 30-day window), shared between: **1 credit = 1,000 transformations, or 1 GB of stored files, or 1 GB of image bandwidth.**
- **Largest image: 10 MB** (25 megapixels). Our own upload limit is 5 MB, and photos are re-encoded smaller before upload, so this never bites.
- Over the limit, Cloudinary asks you to upgrade (the free plan has no surprise bill).
- What that means for us: we store each photo once, never ask Cloudinary to resize it (so ~0 transformations), and the browser caches each photo for an hour. A typical photo after our clean-up is about 0.2–0.4 MB, so 1,000 artisan photos use well under 1 credit of storage, and the remaining ~24 credits cover tens of thousands of photo views a month.

---

## 0. Before you start (on your PC)

You need free accounts at GitHub, MongoDB Atlas, Render, Cloudinary, Vercel and Brevo. Use one email you control, and turn on two-step login wherever offered (these accounts hold your users' data).

**Put the code on GitHub** (I did not do this: it publishes your code). Create a **private** repository on github.com (no README), then in PowerShell in the project folder:

```powershell
git remote add origin https://github.com/YOUR-NAME/service-hub.git
```
```powershell
git push -u origin main
```

`.gitignore` already keeps out `backend/target`, every `.env` file, `backups/` and `.vercel/`. Secrets never go in the repository: only into Render's and GitHub's secret settings.

**Make the staff two-step-login key** (MFA_ENCRYPTION_KEY). Run this and keep the output for step 3:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

Store it in a password manager. If it is lost, staff must set up their authenticator app again; if it leaks, make a new one.

---

## 1. Database: MongoDB Atlas free cluster

1. Sign in at **cloud.mongodb.com** → **Create** a cluster → choose **Free**.
   - Provider/region: **AWS, Frankfurt (eu-central-1)** if offered (closest to Render's Frankfurt region and to Lagos); otherwise another European region.
   - Name: `servicehub`. Create.
2. **Database user** (Atlas shows "Security Quickstart", or go to **Database Access → Add New Database User**):
   - Authentication: Password. Username: `servicehub-app`.
   - Password: click **Autogenerate Secure Password** and copy it. Use letters and digits only (no `@ : / ? # %`), otherwise it must be URL-encoded in the connection string. 24+ characters.
   - Privileges: **Specific privileges → readWrite** on database **`servicehub`** (not "Atlas admin"). The app only needs its own database.
3. **Network access** (**Network Access → Add IP Address**):
   - Render's free plan has **no fixed outgoing IP address**, so Atlas must accept connections from anywhere: **Allow access from anywhere (`0.0.0.0/0`)**.
   - That sounds scary, but the database still requires the user + strong password above, and all traffic is encrypted (TLS). This is the standard setup for Render free + Atlas. With a paid Render plan you can later restrict it.
4. **Connection string**: **Connect → Drivers → Java**. Copy the `mongodb+srv://…` string, put the password in, and add the database name **`/servicehub`** before the `?`:
   ```
   mongodb+srv://servicehub-app:YOUR_PASSWORD@servicehub.xxxxx.mongodb.net/servicehub?retryWrites=true&w=majority&appName=servicehub
   ```
   This goes **only** into Render's `MONGODB_URI` setting (step 3). Never into a file, a commit, a chat or a screenshot.

**Transactions on Atlas.** The app uses multi-document transactions (payments, refunds, connections, reviews). They need a *replica set*. Every Atlas cluster, including the free one, *is* a 3-member replica set, so they work with no extra settings; `retryWrites=true` is the right default. Our tests already run against MongoDB 8 started as a replica set (locally and in GitHub Actions), including a check that a rolled-back transaction leaves nothing behind. How to see it working live: in step 5, pay a connection in the demo. The payment confirmation runs in a transaction and would fail with an error if transactions did not work.

---

## 2. Photos (Cloudinary) and email (Brevo)

**Cloudinary**: sign up at cloudinary.com → **Dashboard** (Programmable Media) → **API Keys** → copy the **API environment variable**. It looks like `cloudinary://123456789012345:AbCdEf...@your-cloud-name`. Keep only the part after `CLOUDINARY_URL=`. It goes into Render's `CLOUDINARY_URL`. Photos are uploaded as *authenticated* (not public): people only see them through our API, which checks they are approved and published.

**Brevo** (email): sign up at brevo.com → **Senders, domains & dedicated IPs → Senders → Add a sender** with an address you own and verify it (best: a domain you own, with Brevo's DNS records added, so mail doesn't land in spam). Then **SMTP & API → SMTP**: note the **login** and create an **SMTP key**. Render settings: `SPRING_MAIL_HOST=smtp-relay.brevo.com`, `SPRING_MAIL_USERNAME=` the login, `SPRING_MAIL_PASSWORD=` the SMTP key; the port **2525** is already set in `render.yaml`.

*No email at all for now?* Set `MAIL_MODE=log` and `REQUIRE_VERIFIED_EMAIL=false` on Render. People can then use the demo without confirming their email, but "forgot password" emails are not sent. The server refuses `MAIL_MODE=log` with email confirmation still switched on, because nobody could ever confirm.

---

## 3. Backend on Render

1. In `vercel.json`, the API address is `https://servicehub-api-38bt.onrender.com` (this demo's Render service; Render added `-38bt` because `servicehub-api` was taken). A new Render service gets its own address: you confirm it in step 3.4.
2. Sign in at **render.com** with GitHub → **New → Blueprint** → choose your repository. Render reads `render.yaml` and shows the service `servicehub-api` (Free, Docker, Frankfurt, health check `/health`).
3. It asks for each secret (`sync: false` in the file):

   | Variable | Value |
   |---|---|
   | `MONGODB_URI` | the Atlas string from step 1 |
   | `PUBLIC_URL` | the Vercel address you will use, e.g. `https://servicehub-demo-mauve.vercel.app` (decide the Vercel project name now; you can change this later) |
   | `CLOUDINARY_URL` | from step 2 |
   | `MFA_ENCRYPTION_KEY` | from step 0 |
   | `SPRING_MAIL_HOST`, `SPRING_MAIL_USERNAME`, `SPRING_MAIL_PASSWORD` | Brevo, step 2 |
   | `MAIL_FROM` | `Service Hub <the-sender-you-verified@…>` |
   | `SUPPORT_EMAIL` | where support cases and Contact us messages should go |
   | `PAYSTACK_SECRET_KEY` | leave **empty** (simulated payments). To try Paystack's test mode later: a `sk_test_…` key and `PAYMENTS_PROVIDER=paystack` |

   Already set by `render.yaml`: `SPRING_PROFILES_ACTIVE=demo`, `PAYMENTS_PROVIDER=simulated`, `IMAGE_STORAGE=cloudinary`, `MAIL_MODE=smtp`, `SPRING_MAIL_PORT=2525`.
4. **Apply**. The first build takes about 5–10 minutes (Maven inside Docker). Open the service: the address at the top is your **API URL**. If it is not exactly `https://servicehub-api-38bt.onrender.com`, change the destination in `vercel.json` to yours, then commit and push.
5. Check: open `https://YOUR-API.onrender.com/health` → `{"status":"UP"}`.
   If the deploy fails, open **Logs**. A line starting `Refusing to start in the demo:` lists every setting that is missing or unsafe, in plain words.
6. **Deploy hook** for GitHub Actions: service → **Settings → Deploy Hook** → copy the URL (it contains a secret key).

**What happens on Render, in short**

- `backend/Dockerfile` builds the app in one container with the full Java toolkit, then copies only the finished program into a small Java-runtime image that runs as a normal (non-root) user.
- Memory: the box has 512 MB *in total*. Java gets 45% for its heap (~230 MB) with caps on the other areas (class data 140 MB, compiled code 48 MB, small thread stacks, at most 40 web threads), and uses the simple "Serial" garbage collector, which has the smallest overhead on a tiny CPU. If memory ever runs out, the app exits and Render restarts it, rather than limping on. Locally, with exactly these settings and a 512 MB cap, it started in about 10 seconds.
- **The 15-minute sleep**: when nobody has used the site for 15 minutes, Render stops the free service to save resources. The next visitor wakes it, which takes **about a minute** (start the container, start Java, connect to Atlas). Meanwhile the site shows a green notice, **"Waking up the server, please wait…"**, and quietly retries. When the server answers, the notice disappears and the page fills in. Reads are retried; a form you submit is only retried when it is certain the server never received it, so nothing is ever sent twice. Vercel waits up to 120 seconds for an answer, which covers the wake-up.
- Restarts also wipe Render's disk. That's why photos live in Cloudinary and the data in Atlas; nothing important is on Render itself.

---

## 4. Frontend on Vercel

1. Sign in at **vercel.com** with GitHub → **Add New → Project** → import the repository. Framework **Vite**, root directory `./` (the defaults; `vercel.json` sets the rest). Name the project to match the `PUBLIC_URL` you chose (e.g. `servicehub-demo`). **Deploy**.
2. `vercel.json` does three jobs:
   - **`/api/*` is forwarded to Render.** The browser only ever talks to `https://servicehub-demo-mauve.vercel.app`, so the login cookie and the CSRF cookie belong to that one site and work exactly as on your PC. No cross-site cookies, and CORS is not even needed.
   - Every other path serves the React app, so a refresh on `/bookings` works.
   - Security headers for the site (Content-Security-Policy, HSTS, nosniff, Permissions-Policy allowing location only for this site).
3. `vercel.json` turns off Vercel's own deploy-on-push (`"git": {"deploymentEnabled": false}`), so that only GitHub Actions deploys, and only after the tests pass. For that, link the project once on your PC:
   ```powershell
   npx vercel link
   ```
   Then open `.vercel\project.json` and note `orgId` and `projectId` (the folder is git-ignored). Create a token at vercel.com → **Account Settings → Tokens**.
4. If the Vercel address differs from the `PUBLIC_URL` you gave Render, change `PUBLIC_URL` on Render (Environment tab; Render restarts the service). `PUBLIC_URL` is used for links in emails and as the only website allowed by CORS.

*Netlify instead of Vercel:* put this in `netlify.toml` (build `npm run build`, publish `dist`):
```toml
[[redirects]]
  from = "/api/*"
  to = "https://servicehub-api-38bt.onrender.com/api/:splat"
  status = 200
  force = true
[[redirects]]
  from = "/*"
  to = "/index.html"
  status = 200
```
Netlify's free plan allows commercial use, but its proxy gives up after about 26 seconds. During a cold start the first reads then fail once and the app's retry carries on until the server is awake, so it still works, just with a longer wait.

---

## 5. GitHub Actions: tests on every push, deploy only when green

`.github/workflows/test-and-deploy.yml` runs on every push and pull request:

1. **Frontend**: `npm ci`, lint, unit tests, production build.
2. **Backend**: all backend tests, with a real MongoDB 8 replica set in Docker (transactions included).
3. **Docker**: the image builds.

Only on a push to **main**, and only if all three passed: start the Render deploy for **that exact commit**, wait until `/health` says UP, then build and deploy the frontend to Vercel. A red test means nothing is deployed.

Add these in GitHub → repository → **Settings → Secrets and variables → Actions**:

| Name | Kind | Value |
|---|---|---|
| `RENDER_DEPLOY_HOOK_URL` | Secret | step 3.6 |
| `VERCEL_TOKEN` | Secret | step 4.3 |
| `VERCEL_ORG_ID` | Secret | `orgId` from `.vercel\project.json` |
| `VERCEL_PROJECT_ID` | Secret | `projectId` from `.vercel\project.json` |
| `API_HEALTH_URL` | Variable | `https://YOUR-API.onrender.com/health` |

Until these exist, the deploy step just says "skipped" and the tests still run. See runs under the repository's **Actions** tab.

---

## 6. The first admin

1. On the live site, register your own account and confirm the email.
2. On Render → Environment, add `ADMIN_BOOTSTRAP_EMAIL` = that email → Save (the service restarts). The log says `First admin created for account …`.
3. **Remove `ADMIN_BOOTSTRAP_EMAIL` again** (the log warns until you do).
4. Log in again, open `/admin`, and set up the two-step login with an authenticator app (required in the demo profile).

---

## A. Live URLs and how to check everything works

Your addresses (fill in):

- Website: `https://servicehub-demo-mauve.vercel.app`
- API (not for people, only for checks): `https://servicehub-api-38bt.onrender.com/health`

**Automatic check** from your PC (25 checks: the site, security headers, `/api` forwarding, cookie flags, CSRF, log in, refresh, log out, `/health`, CORS). It registers a throwaway `livecheck-…@example.com` account (that address never receives mail), or uses yours if you set `LIVE_EMAIL`/`LIVE_PASSWORD`:

```powershell
$env:SITE_URL="https://servicehub-demo-mauve.vercel.app"; $env:API_URL="https://servicehub-api-38bt.onrender.com"; node tests/live-check.mjs
```

It ends with `All checks passed`. If the server was asleep, it waits for it first. I ran this same script against the backend in the demo profile, with the 512 MB memory settings, behind a local HTTPS proxy that forwards `/api` like Vercel does: every check passed. Once your URLs exist, I can run it against them.

**By hand, in the browser (DevTools → Network, filter `api`)**:

1. Open the site after 20 minutes without use: the green **"Waking up the server, please wait…"** notice appears, then the artisans load by themselves.
2. Register, confirm the email from your inbox, log in. `POST /api/v1/auth/login` → 200; **Application → Cookies**: `SESSION` is HttpOnly, Secure, SameSite=Lax, and belongs to the vercel.app address.
3. **Refresh** on My requests: you stay logged in. **Log out**: 204, and My requests now asks you to log in.
4. Send a request to a demo artisan, play the artisan using a second account, pay with **Simulate success** (the demo banner says no real money is taken), chat, mark the job done, review.
5. As an artisan, upload a work photo; approve it in `/admin` → Photos; it shows on the profile. Restart the Render service (Manual Deploy → Restart) and check the photo is still there (it lives in Cloudinary).
6. In Render → Logs: no email addresses, phone numbers or reset/confirm links appear (they show as `<email>`, `<phone>`, `token=<hidden>`).

---

## B. Switching to real Paystack later (checklist)

Do these in order. Don't skip the test round.

1. **Business ready**: registered business (CAC), a Nigerian business bank account, and the lawyer-approved Terms and Privacy Notice (remove the DRAFT banners only then). Refund rules decided.
2. **Paystack business verification**: in the Paystack dashboard, complete *Activate account / Compliance* (business type, CAC documents, ID of directors, bank account, website URL). Paystack must approve it before live keys work.
3. **Test mode first, on the demo**: on Render set `PAYMENTS_PROVIDER=paystack` and `PAYSTACK_SECRET_KEY=sk_test_…` (from Paystack → Settings → API Keys & Webhooks, *Test* tab). In Paystack's **Test** webhook URL put `https://YOUR-API.onrender.com/api/v1/payments/webhook`. (Point it at Render directly: webhooks are server-to-server.) Pay with Paystack's test cards: success, failure, abandoned. Check that the request opens only after success, that a refund in `/admin` comes back as *refunded*, and that the webhook appears in Render's log as accepted.
4. **Production environment**: create a *separate* production setup: a new Render service with `SPRING_PROFILES_ACTIVE=prod` on a **paid** instance (no sleeping, see part D), its own Atlas database/user, and your own domain. The `prod` profile refuses to start with simulated payments, test keys, demo artisans, email off, or insecure cookies. Keep the demo for testing.
5. **Live keys**: `PAYSTACK_SECRET_KEY=sk_live_…` and `PAYSTACK_ALLOW_LIVE=true` on the production service only. Never in GitHub, never on the demo (the demo refuses live keys).
6. **Live webhook URL** in Paystack (Live tab): `https://api.yourdomain.ng/api/v1/payments/webhook` (your production API). The app checks every webhook's signature with the secret key, so unsigned or forged calls are rejected.
7. **Callback/return**: `PUBLIC_URL` must be the production site address (payment returns land on `/payment-return`).
8. **Small real test**: pay ₦1,000 yourself with a real card, then refund it from `/admin`. Confirm both in the Paystack dashboard and in the app.
9. **Watch the first week**: Paystack dashboard vs `/admin` weekly numbers; any "needs review" payments in the logs.

---

## C. Backing up and restoring the Atlas database

The free cluster has **no automatic backups** (Atlas offers paid backups for free clusters as a limited preview, $0.10/day, max $3/month, which may not be available to you; Flex and paid clusters include them). So back up yourself, **weekly** and before every risky change.

One-time setup on your PC:

```powershell
winget install MongoDB.DatabaseTools
```
```powershell
winget install MongoDB.Shell
```

(Open a new PowerShell window afterwards.) Your PC's IP must be allowed in Atlas Network Access (it is, with `0.0.0.0/0`).

Create a **separate backup user** in Atlas → Database Access: username `servicehub-backup`, a different strong password, built-in role **Read and write to any database** (the drill below writes a temporary `servicehub_drill` database, which the app's user is not allowed to touch). Use its connection string, the same as the app's but with this user, for the commands below.

**Back up** (paste the connection string only into this window, never into a file):

```powershell
$env:ATLAS_URI="mongodb+srv://servicehub-backup:PASSWORD@servicehub.xxxxx.mongodb.net/servicehub"; .\scripts\backup-atlas.ps1
```

It writes `backups\atlas-servicehub-<date>.archive.gz` (git-ignored). Login sessions and rate-limit counters are skipped. **It contains personal data**: keep copies encrypted (e.g. a password-protected 7-Zip file) in private cloud storage, keep the last few, delete older ones. Photos are in Cloudinary, not in this file. Cloudinary keeps them, and you can download them from its Media Library.

**Check the backup works (monthly, harmless):**

```powershell
.\scripts\restore-atlas.ps1 -Archive backups\atlas-servicehub-2026-12-06_090000.archive.gz -Drill
```

This restores into a separate `servicehub_drill` database, prints live vs backup counts for each collection, and deletes the copy again. (On the free cluster, the drill copy must fit next to the live data in 512 MB.)

**Real restore (only after a disaster):** suspend the Render service (Settings → Suspend), run the same command **without** `-Drill` (it asks you to type the database name), then Resume. Everything after the backup is lost, and everyone has to log in again.

The older `scripts\backup.ps1` / `restore.ps1` / `restore-drill.ps1` are for the local Docker database.

---

## D. What it costs to remove the sleep (when you have real users)

Prices in US dollars per month, checked 6 Dec 2026 (they change; Naira amounts depend on the exchange rate and your card's fees).

| Item | Free now | First paid step | Why |
|---|---|---|---|
| Render web service | $0 (sleeps) | **Starter $7** (512 MB, always on) | Removes the sleep and the 1-minute wait. For real traffic with Java, **Standard $25** (2 GB, 1 CPU) is more comfortable. |
| MongoDB Atlas | $0 (M0, 512 MB, no backups) | **Flex $8–30** (5 GB, usage-based, capped at $30) | Room to grow and backups included. Dedicated **M10 ≈ $57** when you need guaranteed performance. |
| Vercel | $0 (Hobby, non-commercial only) | **Pro $20 per team member** | Hobby isn't allowed for a business. Alternatives: Netlify or Cloudflare Pages free plans allow commercial use ($0). |
| Cloudinary | $0 (25 credits) | Plus, about $89–99 | Only if photos outgrow 25 credits; unlikely for a long time. |
| Brevo email | $0 (300/day) | Starter, from about $9 | When you send over 300 emails a day. |
| Domain (`.ng` or `.com.ng`) | none | about $10–40 a **year** | Your own address, better email delivery. |

**Realistic totals**

- **Just stop the sleep:** Render Starter **≈ $7/month**, everything else free.
- **Small real business (recommended):** Render Starter $7 + Atlas Flex ~$8–15 + Netlify/Cloudflare $0 (or Vercel Pro $20) + domain ≈ **$15–45 a month**.
- **Growing:** Render Standard $25 + Atlas M10 $57 + Vercel Pro $20 ≈ **$100 a month**.

A "keep-awake" pinger (pinging `/health` every 10 minutes) can keep the free instance awake, since one service running all month (~744 h) fits in the 750 free hours. It's fine for a demo, but not a business setup: free instances can still be restarted at any time and have no support.

---

## Troubleshooting

| Symptom | Likely cause |
|---|---|
| Render log: `Refusing to start in the demo:` | The lines after it name each missing or unsafe setting. Fix them on the Environment tab. |
| `MongoTimeoutException`, or the app can't reach the database | Atlas Network Access doesn't include `0.0.0.0/0`, wrong password, or special characters in the password not URL-encoded. |
| Emails never arrive | Not port 2525, sender not verified in Brevo, or check Render logs for `Notification … failed`. |
| Logged out after every refresh | The site is being used at the onrender.com address, or `vercel.json` points somewhere else. Cookies belong to one address: always open the vercel.app address; `/api` must go through it. |
| `ROUTER_EXTERNAL_TARGET_ERROR` | Vercel waited 120 s and Render didn't answer: the deploy failed or the service is suspended (out of free hours). Check the Render dashboard. |
| Photos disappear after a restart | `IMAGE_STORAGE` isn't `cloudinary` (the demo profile refuses to start like that). |
| IP-based limits can be dodged by calling `onrender.com` directly | Known limit of the free setup: the API is reachable directly as well as via Vercel, so a determined person can fake the "client IP" for IP-based limits (sign-up, login per IP, Contact us). Per-account limits, per-email login lockout and CSRF are unaffected. With a paid setup, put the API on your own domain behind Cloudflare. |
