// Stage 3 end-to-end check against the real backend, through the Vite /api proxy.
// Needs the backend (local profile) and `VITE_USE_MOCK=false npm run dev`. Usage:
//   node tests/real-request-flow.mjs http://127.0.0.1:5174
const base = (process.argv[2] || 'http://127.0.0.1:5173') + '/api/v1'
let failures = 0
const check = (label, ok, extra = '') => { console.log(`${ok ? 'PASS' : 'FAIL'}  ${label}${ok ? '' : '  ' + extra}`); if (!ok) failures++ }

/** A tiny browser: keeps cookies and sends the CSRF token on unsafe requests. */
function browser() {
  const jar = new Map()
  const cookieHeader = () => [...jar].map(([k, v]) => `${k}=${v}`).join('; ')
  async function call(method, path, body, extra = {}) {
    if (method !== 'GET' && !jar.has('XSRF-TOKEN')) await call('GET', '/auth/csrf')
    const headers = { Accept: 'application/json', ...extra }
    if (jar.size) headers.Cookie = cookieHeader()
    if (method !== 'GET') headers['X-XSRF-TOKEN'] = jar.get('XSRF-TOKEN')
    if (body !== undefined) headers['Content-Type'] = 'application/json'
    const res = await fetch(base + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) })
    for (const c of res.headers.getSetCookie()) {
      const [pair] = c.split(';'); const i = pair.indexOf('=')
      const name = pair.slice(0, i), value = pair.slice(i + 1)
      if (!value || /max-age=0/i.test(c)) jar.delete(name); else jar.set(name, value)
    }
    const text = await res.text()
    let json = null; try { json = JSON.parse(text) } catch { /* not JSON */ }
    return { status: res.status, json, text, headers: res.headers }
  }
  return { get: (p) => call('GET', p), post: (p, b = {}, h) => call('POST', p, b, h) }
}

// Letters only: long numbers in names are rejected as phone numbers.
const tag = Array.from({ length: 6 }, () => String.fromCharCode(97 + Math.floor(Math.random() * 26))).join('')
const PRIVATE = { customerName: 'Ngozi Adebanjo-Clarke', phone: '0812 345 6789', email: `ngozi.${tag}@example.test`, address: '22 Bourdillon Road, Ikoyi' }

const artisan = browser(), customer = browser()
for (const [b, name, email] of [[artisan, 'Kemi Pipes', `kemi.${tag}@example.test`], [customer, PRIVATE.customerName, PRIVATE.email]]) {
  await b.post('/auth/register', { fullName: name, email, password: 'correct horse 1', intent: 'customer' })
  check(`${name} logs in`, (await b.post('/auth/login', { email, password: 'correct horse 1' })).status === 200)
}

const profile = await artisan.post('/providers', {
  displayName: `Kemi Pipes ${tag}`, primaryCategory: 'Plumber', bio: 'Leak repairs and new fittings.', state: 'Lagos', baseArea: 'Yaba',
  serviceAreas: ['Yaba', 'Surulere'], phone: '08031234567',
  services: [{ category: 'Plumber', name: 'Leak repair', description: 'Fix a leaking pipe.', pricingType: 'starting', priceKobo: 1500000 }],
})
const providerId = profile.json?.id
await artisan.post(`/providers/${providerId}/publication`, { published: true })
check('artisan profile published', (await customer.get(`/providers/${providerId}`)).status === 200, profile.text.slice(0, 200))

const tomorrow = new Date(Date.now() + 86400000).toISOString().slice(0, 10)
const body = { providerId, service: 'Leak repair', serviceCategory: 'Plumber', answers: { requestDetails: 'Bathroom pipe leaking under the sink.', date: tomorrow },
  state: 'Lagos', area: 'Surulere', address: PRIVATE.address, date: tomorrow, budgetKobo: 2000000, customerName: PRIVATE.customerName, phone: PRIVATE.phone, email: PRIVATE.email }
const key = { 'Idempotency-Key': crypto.randomUUID() }
const created = await customer.post('/requests', body, key)
const id = created.json?.id
check('request created free, pending, unpaid', created.status === 201 && created.json.status === 'pending' && created.json.connection.state === 'unpaid', created.text.slice(0, 300))
const retry = await customer.post('/requests', body, key)
check('retry with same key returns the same request', retry.status === 200 && retry.json?.id === id && retry.headers.get('idempotent-replayed') === 'true')

const leaks = (text) => [PRIVATE.customerName, 'Ngozi', PRIVATE.phone, PRIVATE.email, 'Bourdillon'].filter((s) => text.includes(s))
const inbox = await artisan.get(`/providers/${providerId}/requests`)
check('artisan inbox lists the request', inbox.status === 200 && inbox.text.includes(id))
check('artisan inbox has no customer contact or address', leaks(inbox.text).length === 0, leaks(inbox.text).join(', '))
const reply = await artisan.post(`/requests/${id}/provider-response`, { response: 'available' })
check('artisan says available (free)', reply.status === 200 && reply.json.status === 'available')
check('reply response has no customer contact', leaks(reply.text).length === 0, leaks(reply.text).join(', '))

const history = await customer.get('/requests')
check('customer history shows available + own details', history.json?.[0]?.status === 'available' && history.json[0].phone === PRIVATE.phone)
const cancel = await customer.post(`/requests/${id}/cancel`)
check('customer cancels before paying', cancel.status === 200 && cancel.json.status === 'cancelled')
check('artisan cannot reply after cancel (409)', (await artisan.post(`/requests/${id}/provider-response`, { response: 'declined' })).status === 409)
check('connection fee comes from the server', (await customer.get('/connection-fee')).json?.amountKobo === 100000)

console.log(failures ? `\n${failures} check(s) failed` : '\nAll checks passed')
process.exit(failures ? 1 : 0)
