// Checks a DEPLOYED Service Hub (frontend on Vercel, /api forwarded to Render).
// Run it from your computer after deploying:
//
//   $env:SITE_URL="https://servicehub-demo-mauve.vercel.app"; node tests/live-check.mjs
//
// Optional: $env:API_URL="https://servicehub-api-38bt.onrender.com" (checks /health
// and CORS on the backend directly). $env:LIVE_EMAIL / $env:LIVE_PASSWORD use an
// existing account; otherwise a throwaway account livecheck-<time>@example.com
// is registered (example.com never receives mail, so nobody is emailed).
//
// It acts like one browser: it keeps the cookies the site sets and sends the
// CSRF token back, exactly as the React app does.

const SITE = (process.env.SITE_URL || '').replace(/\/$/, '')
const API = (process.env.API_URL || '').replace(/\/$/, '')
if (!SITE.startsWith('https://')) {
  console.error('Set SITE_URL to the https:// address of the deployed frontend.')
  process.exit(2)
}

const jar = new Map() // name -> { value, attributes }
let failures = 0
const ok = (label) => console.log(`  ok   ${label}`)
const bad = (label, detail = '') => { failures += 1; console.log(`  FAIL ${label}${detail ? `: ${detail}` : ''}`) }
const check = (condition, label, detail) => (condition ? ok(label) : bad(label, detail))

function remember(response) {
  for (const line of response.headers.getSetCookie?.() || []) {
    const [pair, ...attributes] = line.split(';').map((part) => part.trim())
    const at = pair.indexOf('=')
    const name = pair.slice(0, at)
    const value = pair.slice(at + 1)
    const attrs = attributes.map((a) => a.toLowerCase())
    if (!value || attrs.some((a) => a === 'max-age=0' || a.startsWith('expires=thu, 01 jan 1970'))) jar.delete(name)
    else jar.set(name, { value, attrs })
  }
}

const cookieHeader = () => [...jar].map(([name, c]) => `${name}=${c.value}`).join('; ')

/** fetch with this "browser's" cookies; waits for a sleeping free backend (up to 2 minutes). */
async function call(method, path, body, headers = {}) {
  const started = Date.now()
  for (;;) {
    const response = await fetch(SITE + path, {
      method,
      redirect: 'manual',
      headers: { Accept: 'application/json', ...(body ? { 'Content-Type': 'application/json' } : {}), ...(jar.size ? { Cookie: cookieHeader() } : {}), ...headers },
      body: body ? JSON.stringify(body) : undefined,
    })
    const json = (response.headers.get('content-type') || '').includes('json')
    const waking = !json && response.status !== 204 && (response.status === 503 || response.status === 502 || response.status === 504 || response.ok)
    if (waking && method === 'GET' && Date.now() - started < 120000) {
      if (Date.now() - started < 3000) console.log('  ...  server is waking up (free plan), waiting')
      await new Promise((resolve) => setTimeout(resolve, 5000))
      continue
    }
    remember(response)
    return { status: response.status, headers: response.headers, data: json ? await response.json().catch(() => null) : null }
  }
}

async function csrfHeader() {
  const { data } = await call('GET', '/api/v1/auth/csrf')
  return { [data.headerName || 'X-XSRF-TOKEN']: data.token }
}

console.log(`Checking ${SITE}\n`)

console.log('1. The site itself')
const page = await fetch(SITE + '/providers', { redirect: 'manual' })
check(page.status === 200 && (page.headers.get('content-type') || '').includes('text/html'), 'a deep link (/providers) serves the React app', `status ${page.status}`)
for (const header of ['strict-transport-security', 'content-security-policy', 'x-content-type-options']) {
  check(page.headers.get(header), `security header ${header}`)
}

console.log('\n2. /api is forwarded to the backend (one site for the browser)')
const csrf = await call('GET', '/api/v1/auth/csrf')
check(csrf.status === 200 && csrf.data?.token, 'GET /api/v1/auth/csrf answers through the site', `status ${csrf.status}`)
const xsrf = jar.get('XSRF-TOKEN')
check(xsrf, 'XSRF-TOKEN cookie is set for this site')
check(xsrf?.attrs.includes('secure'), 'XSRF-TOKEN cookie is Secure')
check(!xsrf?.attrs.some((a) => a.startsWith('domain=')), 'cookies belong to the site host only (no Domain=)')
const anonymous = await call('GET', '/api/v1/me')
check(anonymous.status === 401, 'GET /api/v1/me without login is 401', `status ${anonymous.status}`)

console.log('\n3. Log in, refresh, log out')
let email = process.env.LIVE_EMAIL
const password = process.env.LIVE_PASSWORD || `LiveCheck${Date.now()}x`
if (!email) {
  email = `livecheck-${Date.now()}@example.com`
  const registered = await call('POST', '/api/v1/auth/register', { fullName: 'Live Check', email, password, intent: 'customer' }, await csrfHeader())
  check(registered.status === 201, `registered throwaway account ${email}`, `status ${registered.status} ${JSON.stringify(registered.data)}`)
  jar.delete('SESSION') // start the login from a logged-out browser
}
const noToken = await call('POST', '/api/v1/auth/login', { email, password })
check(noToken.status === 403, 'login WITHOUT the CSRF header is refused (403)', `status ${noToken.status}`)
const login = await call('POST', '/api/v1/auth/login', { email, password }, await csrfHeader())
check(login.status === 200, 'POST /api/v1/auth/login', `status ${login.status} ${JSON.stringify(login.data)}`)
const session = jar.get('SESSION')
check(session, 'SESSION cookie set')
check(session?.attrs.includes('httponly'), 'SESSION cookie is HttpOnly (JavaScript cannot read it)')
check(session?.attrs.includes('secure'), 'SESSION cookie is Secure (HTTPS only)')
check(session?.attrs.includes('samesite=lax'), 'SESSION cookie is SameSite=Lax')
const me = await call('GET', '/api/v1/me')
check(me.status === 200 && me.data?.email === email.toLowerCase(), 'GET /api/v1/me knows who is logged in')
const refreshed = await call('GET', '/api/v1/me') // a page refresh sends the same cookies again
check(refreshed.status === 200, '"refresh": still logged in with the same cookies')
const logout = await call('POST', '/api/v1/auth/logout', {}, await csrfHeader())
check(logout.status === 204, 'POST /api/v1/auth/logout is 204', `status ${logout.status}`)
check(!jar.has('SESSION'), 'SESSION cookie removed by logout')
const after = await call('GET', '/api/v1/me')
check(after.status === 401, 'after logout, /api/v1/me is 401 again', `status ${after.status}`)

if (API) {
  console.log('\n4. Backend directly')
  const health = await fetch(API + '/health').then(async (r) => ({ status: r.status, body: await r.text() }))
  check(health.status === 200 && health.body.includes('"UP"'), 'GET /health is UP', `${health.status} ${health.body.slice(0, 80)}`)
  const actuator = await fetch(API + '/actuator/env')
  check(actuator.status !== 200, 'no other actuator endpoints (/actuator/env is not 200)')
  const preflight = (origin) => fetch(API + '/api/v1/auth/login', { method: 'OPTIONS', headers: { Origin: origin, 'Access-Control-Request-Method': 'POST' } })
  const stranger = await preflight('https://evil.example')
  check(!stranger.headers.get('access-control-allow-origin'), 'CORS: another website is not allowed', `status ${stranger.status}`)
  const own = await preflight(SITE)
  check(own.headers.get('access-control-allow-origin') === SITE, 'CORS: the frontend origin is allowed (PUBLIC_URL matches SITE_URL)')
}

console.log(failures ? `\n${failures} check(s) FAILED` : '\nAll checks passed')
process.exit(failures ? 1 : 0)
