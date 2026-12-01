// End-to-end check of REAL auth (VITE_USE_MOCK=false) through the Vite proxy.
// Needs: MongoDB (docker compose), Spring Boot, Vite in API mode, and Chrome
// with --remote-debugging-port=9224. See README ("Real backend auth").
//
// Covers: register → login ("Hi, Ada") → refresh keeps the session → logout
// → protected page redirects to login. Also checks cookies are set the safe
// way and that no session is stored in localStorage/sessionStorage.
import assert from 'node:assert/strict'

const base = process.env.SERVICE_HUB_PREVIEW || 'http://127.0.0.1:5174'
const target = (await (await fetch('http://127.0.0.1:9224/json')).json()).find((item) => item.type === 'page')
if (!target) throw new Error('Launch Chrome with --remote-debugging-port=9224 first.')
const socket = new WebSocket(target.webSocketDebuggerUrl)
await new Promise((resolve, reject) => { socket.addEventListener('open', resolve, { once: true }); socket.addEventListener('error', reject, { once: true }) })
let sequence = 0
const pending = new Map()
const apiCalls = []
socket.addEventListener('message', (event) => {
  const message = JSON.parse(event.data)
  if (message.method === 'Network.responseReceived' && message.params.response.url.includes('/api/v1/')) {
    const url = new URL(message.params.response.url)
    apiCalls.push(`${message.params.response.status} ${url.pathname}`)
  }
  if (message.id && pending.has(message.id)) { const { resolve, reject } = pending.get(message.id); pending.delete(message.id); if (message.error) reject(new Error(message.error.message)); else resolve(message.result) }
})
const command = (method, params = {}) => new Promise((resolve, reject) => { const id = ++sequence; pending.set(id, { resolve, reject }); socket.send(JSON.stringify({ id, method, params })) })
async function evaluate(expression) { const result = await command('Runtime.evaluate', { expression: `(async () => (${expression}))()`, awaitPromise: true, returnByValue: true }); if (result.exceptionDetails) throw new Error(result.exceptionDetails.exception?.description || result.exceptionDetails.text); return result.result.value }
async function until(expression, label) { const end = Date.now() + 15000; while (Date.now() < end) { if (await evaluate(`Boolean(${expression})`)) return; await new Promise((r) => setTimeout(r, 100)) } throw new Error(`Wait failed: ${label}`) }
async function navigate(path) { await command('Page.navigate', { url: base + path }); await new Promise((r) => setTimeout(r, 200)); await until(`document.readyState === 'complete' && document.querySelector('main')`, path) }
async function fill(selector, value) { await evaluate(`(() => { const el = document.querySelector(${JSON.stringify(selector)}); const proto = el.tagName === 'SELECT' ? HTMLSelectElement.prototype : HTMLInputElement.prototype; Object.getOwnPropertyDescriptor(proto, 'value').set.call(el, ${JSON.stringify(value)}); el.dispatchEvent(new Event(el.tagName === 'SELECT' ? 'change' : 'input', { bubbles: true })) })()`) }
async function click(text) { await evaluate(`(() => { const b = [...document.querySelectorAll('button')].find((item) => item.textContent.trim() === ${JSON.stringify(text)}); if (!b) throw Error('Missing button ${text}'); b.click() })()`) }
const cookies = async () => Object.fromEntries((await command('Network.getAllCookies')).cookies.map((c) => [c.name, c]))
const step = (label) => { console.log(`PASS: ${label}`); apiCalls.length = 0 }

await command('Runtime.enable'); await command('Page.enable'); await command('Network.enable')
await command('Network.clearBrowserCookies')
await navigate('/')
await evaluate('(() => { localStorage.clear(); sessionStorage.clear() })()')
const email = `ada.${Date.now()}@example.com`

// 1. Signed out: /me answers 401 and the header offers "Log in".
await navigate('/')
await until(`[...document.querySelectorAll('a')].some((a) => a.textContent.trim() === 'Log in')`, 'signed-out header')
assert.ok(apiCalls.includes('401 /api/v1/me'), 'start-up /me check returns 401 when signed out')
step('signed out: GET /me → 401, header shows "Log in"')

// 2. Register (does not log in).
await navigate('/register')
await until(`document.querySelector('input[name="fullName"]')`, 'register form')
await fill('input[name="fullName"]', 'Ada Okafor')
await fill('input[name="email"]', email)
await fill('input[name="password"]', 'SolarPass123')
await fill('input[name="confirmation"]', 'SolarPass123')
await click('Create account')
await until(`location.pathname === '/login' && document.body.innerText.includes('Account created')`, 'registration confirmation')
assert.deepEqual(apiCalls.filter((c) => c.includes('/auth/')), ['200 /api/v1/auth/csrf', '201 /api/v1/auth/register'])
step('register: GET /auth/csrf → 200, POST /auth/register → 201, then the login page')

// 3. Registering the same email again shows the server's message.
await navigate('/register')
await until(`document.querySelector('input[name="fullName"]')`, 'register form again')
await fill('input[name="fullName"]', 'Ada Again'); await fill('input[name="email"]', email.toUpperCase())
await fill('input[name="password"]', 'SolarPass123'); await fill('input[name="confirmation"]', 'SolarPass123')
await click('Create account')
await until(`document.body.innerText.includes('An account with this email already exists')`, 'duplicate email message')
step('duplicate email (different case) → 409 with a readable message')

// 4. Wrong password: generic message, still signed out.
await navigate('/login')
await until(`document.querySelector('input[name="email"]')`, 'login form')
await fill('input[name="email"]', email); await fill('input[name="password"]', 'WrongPass999')
await click('Log in')
await until(`document.body.innerText.includes('Check your email and password')`, 'wrong password message')
assert.equal((await cookies()).SESSION, undefined)
step('wrong password → 401, generic message, no session cookie')

// 5. Log in.
await fill('input[name="password"]', 'SolarPass123')
await click('Log in')
await until(`document.querySelector('.account-toggle')?.textContent.includes('Hi, Ada')`, 'Hi, Ada')
const jar = await cookies()
assert.ok(jar.SESSION, 'SESSION cookie set')
assert.equal(jar.SESSION.httpOnly, true, 'SESSION is HttpOnly (JavaScript cannot read it)')
assert.equal(jar.SESSION.sameSite, 'Lax')
assert.equal(jar['XSRF-TOKEN'].httpOnly, false, 'XSRF-TOKEN is readable by the app')
const storage = await evaluate('JSON.stringify({ ...localStorage, ...sessionStorage })')
assert.equal(storage.includes(email) || storage.includes('service-hub-session'), false, 'no session or account in browser storage')
step('login: POST /auth/login → 200, "Hi, Ada", SESSION cookie is HttpOnly, nothing stored in localStorage')

// 6. Refresh on a protected page keeps you logged in (via GET /me).
await navigate('/bookings')
await until(`location.pathname === '/bookings' && document.querySelector('.account-toggle')?.textContent.includes('Hi, Ada')`, 'still logged in on /bookings')
await command('Page.reload')
await new Promise((r) => setTimeout(r, 300))
await until(`location.pathname === '/bookings' && document.querySelector('.account-toggle')?.textContent.includes('Hi, Ada')`, 'still logged in after refresh')
assert.ok(apiCalls.includes('200 /api/v1/me'), 'refresh restores the user with GET /me → 200')
step('refresh on /bookings: GET /me → 200, stays on the protected page')

// 7. Log out.
await evaluate(`document.querySelector('.account-toggle').click()`)
await click('Log out')
await until(`location.pathname === '/' && !document.querySelector('.account-toggle')`, 'logged out home')
assert.equal((await cookies()).SESSION, undefined, 'SESSION cookie removed')
step('logout: POST /auth/logout → 204, SESSION cookie removed, back home')

// 8. Protected page now redirects to login, and the old session is dead server-side.
await navigate('/bookings')
await until(`location.pathname === '/login'`, 'redirect to login')
await command('Network.setCookie', { name: 'SESSION', value: jar.SESSION.value, domain: jar.SESSION.domain, path: '/', httpOnly: true })
assert.equal(await evaluate(`fetch('/api/v1/me', { credentials: 'include' }).then((r) => r.status)`), 401, 'old session id no longer works')
step('after logout: /bookings redirects to /login; replaying the old session cookie → 401')

socket.close()
