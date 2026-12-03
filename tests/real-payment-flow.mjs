// Stage 4 end-to-end check against the real backend (simulated gateway), through
// the Vite /api proxy. Needs the backend (local profile) and
// `VITE_USE_MOCK=false npm run dev`. Usage:
//   node tests/real-payment-flow.mjs http://127.0.0.1:5174 [--leave-available]
// --leave-available stops after the artisan says "available" and prints the
// customer login, so you can click "Connect" in the browser yourself.
const base = (process.argv[2] || 'http://127.0.0.1:5173') + '/api/v1'
const leaveAvailable = process.argv.includes('--leave-available')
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
  return { get: (p) => call('GET', p), post: (p, b = {}, h) => call('POST', p, b, h), patch: (p, b = {}) => call('PATCH', p, b) }
}

const tag = Array.from({ length: 6 }, () => String.fromCharCode(97 + Math.floor(Math.random() * 26))).join('')
const password = 'correct horse 1'
const artisan = browser(), customer = browser()
const emails = { artisan: `pay.artisan.${tag}@example.test`, customer: `pay.customer.${tag}@example.test` }
for (const [b, name, email] of [[artisan, 'Sola Pipes', emails.artisan], [customer, 'Chika Obi', emails.customer]]) {
  await b.post('/auth/register', { fullName: name, email, password, intent: 'customer' })
  await b.post('/auth/login', { email, password })
}
const profile = await artisan.post('/providers', { displayName: `Sola Pipes ${tag}`, primaryCategory: 'Plumber', bio: 'Leak repairs and new fittings.',
  state: 'Lagos', baseArea: 'Yaba', serviceAreas: ['Yaba', 'Surulere'], phone: '08031234567',
  services: [{ category: 'Plumber', name: 'Leak repair', description: 'Fix a leaking pipe.', pricingType: 'starting', priceKobo: 1500000 }] })
const providerId = profile.json.id
await artisan.post(`/providers/${providerId}/publication`, { published: true })
const created = await customer.post('/requests', { providerId, service: 'Leak repair', serviceCategory: 'Plumber',
  answers: { requestDetails: 'Toilet cistern keeps running.' }, state: 'Lagos', area: 'Yaba', address: '5 Example Close',
  customerName: 'Chika Obi', phone: '08055556666' }, { 'Idempotency-Key': crypto.randomUUID() })
const id = created.json.id
check('artisan says available', (await artisan.post(`/requests/${id}/provider-response`, { response: 'available' })).json?.status === 'available')

if (leaveAvailable) {
  console.log(`\nReady for the browser: log in as ${emails.customer} / ${password}\nthen open /booking-confirmation/${id}`)
  process.exit(failures ? 1 : 0)
}

check('fee says demo mode', (await customer.get('/connection-fee')).json?.demoMode === true)
const start = await customer.post(`/requests/${id}/payment-checkout`, {}, { 'Idempotency-Key': crypto.randomUUID() })
check('checkout: server price, simulated gateway', start.json?.amountKobo === 100000 && start.json?.provider === 'simulated', start.text.slice(0, 200))
const ref = start.json.reference
check('no "paid" flag can connect', (await customer.post(`/payments/${ref}/verify`, { paid: true })).json?.state === 'checkout_pending')
check('artisan cannot complete the demo checkout', (await artisan.post(`/demo-checkout/${ref}/outcome`, { outcome: 'success' })).status === 404)
const done = await customer.post(`/demo-checkout/${ref}/outcome`, { outcome: 'success' })
check('simulated success → confirmed', done.json?.state === 'confirmed', done.text.slice(0, 200))
check('request is connected', (await customer.get(`/requests/${id}`)).json?.status === 'connected')
check('artisan sees connected', (await artisan.get(`/requests/${id}/connection`)).json?.state === 'confirmed')
check('paying again is refused', (await customer.post(`/requests/${id}/payment-checkout`, {}, { 'Idempotency-Key': crypto.randomUUID() })).status === 409)

// Stage 5: contacts and chat for the paid pair only.
const artisanContact = await customer.get(`/requests/${id}/contact`)
check('customer gets the artisan\'s number', artisanContact.json?.phone === '08031234567', artisanContact.text.slice(0, 200))
const customerContact = await artisan.get(`/requests/${id}/contact`)
check('artisan gets the customer\'s number and address', customerContact.json?.phone === '08055556666' && customerContact.json?.address === '5 Example Close')
await customer.post(`/requests/${id}/messages`, { body: 'Hello, can you come tomorrow?', clientMessageId: `msg-${tag}-1` })
const thread = await artisan.post(`/requests/${id}/messages`, { body: 'Yes, 10am.', clientMessageId: `msg-${tag}-2` })
check('both can chat, in order', thread.json?.map((m) => m.role).join(',') === 'customer,provider')
const outsider = browser()
await outsider.post('/auth/register', { fullName: 'Nosy Person', email: `nosy.${tag}@example.test`, password, intent: 'customer' })
await outsider.post('/auth/login', { email: `nosy.${tag}@example.test`, password })
check('an outsider gets 404 for contact and chat', (await outsider.get(`/requests/${id}/contact`)).status === 404 && (await outsider.get(`/requests/${id}/messages`)).status === 404)
check('an empty message is refused', (await artisan.post(`/requests/${id}/messages`, { body: '  ' })).status === 400)
check('an outsider cannot mark the job agreed', (await outsider.patch(`/requests/${id}/job-status`, { status: 'accepted' })).status === 404)
check('the customer marks the job agreed', (await customer.patch(`/requests/${id}/job-status`, { status: 'accepted' })).json?.jobStatus === 'accepted')
check('the artisan moves it to in progress', (await artisan.patch(`/requests/${id}/job-status`, { status: 'in_progress' })).json?.jobStatus === 'in_progress')
check('no review before the job is done', (await customer.post(`/requests/${id}/review`, { rating: 5 })).status === 409)
check('the customer marks the job done', (await customer.patch(`/requests/${id}/job-status`, { status: 'completed' })).json?.jobStatus === 'completed')

// Reviews: the paying customer, once; the artisan replies once; the rating is the server's.
const posted = await customer.post(`/requests/${id}/review`, { rating: 4, comment: 'Quick and tidy.' })
check('the customer posts a 4-star review', posted.status === 201 && posted.json?.authorName === 'Chika O.', posted.text.slice(0, 200))
check('only one review per job', (await customer.post(`/requests/${id}/review`, { rating: 5 })).status === 409)
check('the artisan replies once', (await artisan.post(`/reviews/${id}/reply`, { text: 'Thank you, Chika!' })).status === 200
  && (await artisan.post(`/reviews/${id}/reply`, { text: 'Again' })).status === 409)
const shown = await outsider.get(`/providers/${providerId}`)
check('the public profile shows the server-calculated rating', shown.json?.rating === 4 && shown.json?.reviewCount === 1, shown.text.slice(0, 200))
console.log(failures ? `\n${failures} check(s) failed` : '\nAll checks passed')
process.exit(failures ? 1 : 0)
