// Stage 6 end-to-end check against the real backend, through the Vite /api proxy:
// review request → staff refund (simulated gateway) → chat closed; plus Contact us.
// Staff accounts are made ADMIN directly in MongoDB, so pass its connection string:
//   $env:MONGO_URI="mongodb://localhost:27018/servicehub?replicaSet=rs0"
//   node tests/real-support-flow.mjs http://127.0.0.1:5173
import { execFileSync } from 'node:child_process'

const base = (process.argv[2] || 'http://127.0.0.1:5173') + '/api/v1'
const mongoUri = process.env.MONGO_URI || 'mongodb://localhost:27018/servicehub?replicaSet=rs0'
let failures = 0
const check = (label, ok, extra = '') => { console.log(`${ok ? 'PASS' : 'FAIL'}  ${label}${ok ? '' : '  ' + extra}`); if (!ok) failures++ }

function browser() {
  const jar = new Map()
  async function call(method, path, body, extra = {}) {
    if (method !== 'GET' && !jar.has('XSRF-TOKEN')) await call('GET', '/auth/csrf')
    const headers = { Accept: 'application/json', ...extra }
    if (jar.size) headers.Cookie = [...jar].map(([k, v]) => `${k}=${v}`).join('; ')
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
    return { status: res.status, json, text }
  }
  return { get: (p) => call('GET', p), post: (p, b = {}, h) => call('POST', p, b, h) }
}

const tag = Array.from({ length: 6 }, () => String.fromCharCode(97 + Math.floor(Math.random() * 26))).join('')
const password = 'correct horse 1'
const key = () => ({ 'Idempotency-Key': crypto.randomUUID() })
const people = { artisan: browser(), customer: browser(), staff: browser() }
for (const [role, b] of Object.entries(people)) {
  await b.post('/auth/register', { fullName: `Test ${role}`, email: `support.${role}.${tag}@example.test`, password, intent: 'customer' })
}
// Make the staff account an ADMIN (the app never lets anyone give themselves this role).
execFileSync('mongosh', ['--quiet', mongoUri, '--eval', `db.users.updateOne({email:"support.staff.${tag}@example.test"},{$addToSet:{roles:"ADMIN"}})`])
for (const [role, b] of Object.entries(people)) await b.post('/auth/login', { email: `support.${role}.${tag}@example.test`, password })
const { artisan, customer, staff } = people

const profile = await artisan.post('/providers', { displayName: `Bola Fix ${tag}`, primaryCategory: 'Plumber', bio: 'Leak repairs.', state: 'Lagos',
  baseArea: 'Yaba', serviceAreas: ['Yaba'], phone: '08031234567',
  services: [{ category: 'Plumber', name: 'Leak repair', description: 'Fix a leaking pipe.', pricingType: 'starting', priceKobo: 1500000 }] })
await artisan.post(`/providers/${profile.json.id}/publication`, { published: true })
const id = (await customer.post('/requests', { providerId: profile.json.id, service: 'Leak repair', serviceCategory: 'Plumber',
  answers: { requestDetails: 'Pipe under the sink leaks.' }, area: 'Yaba', address: '3 Example Road', customerName: 'Test customer', phone: '08055556666' }, key())).json.id
await artisan.post(`/requests/${id}/provider-response`, { response: 'available' })
const ref = (await customer.post(`/requests/${id}/payment-checkout`, {}, key())).json.reference
check('paid and connected', (await customer.post(`/demo-checkout/${ref}/outcome`, { outcome: 'success' })).json?.state === 'confirmed')

const opened = await customer.post(`/requests/${id}/support`, { reason: 'The artisan has not replied for three days.' })
check('customer opens a review', opened.json?.status === 'open', opened.text.slice(0, 200))
check('request is under review', (await customer.get(`/requests/${id}`)).json?.status === 'refund_required')
check('customer cannot see the staff queue', (await customer.get('/admin/support')).status === 403)
const decided = await staff.post(`/admin/support/${opened.json.id}/decision`, { decision: 'refund', note: 'No reply from the artisan' })
check('staff refund is confirmed by the gateway', decided.json?.status === 'refunded' && decided.json?.refund?.status === 'processed', decided.text.slice(0, 200))
check('request shows refunded', (await customer.get(`/requests/${id}`)).json?.status === 'refunded')
check('chat and contacts are closed', (await customer.get(`/requests/${id}/contact`)).status === 403)

const anonymous = browser()
const receipt = await anonymous.post('/contact', { name: 'Ada Visitor', email: `visitor.${tag}@example.test`, message: 'How long do refunds take?' })
check('contact form: received, not claimed as delivered', receipt.status === 202 && receipt.json?.received === true && receipt.json?.delivered === false)

console.log(failures ? `\n${failures} check(s) failed` : '\nAll checks passed')
process.exit(failures ? 1 : 0)
