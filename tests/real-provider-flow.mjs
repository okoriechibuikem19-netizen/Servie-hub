// Stage 2 end-to-end check against the real backend, through the Vite /api proxy
// (the same path the browser uses). Needs the backend (local profile, demo data
// on) and `VITE_USE_MOCK=false npm run dev`. Usage:
//   node tests/real-provider-flow.mjs http://127.0.0.1:5174
const base = (process.argv[2] || 'http://127.0.0.1:5173') + '/api/v1'
let failures = 0
const check = (label, ok, extra = '') => { console.log(`${ok ? 'PASS' : 'FAIL'}  ${label}${ok ? '' : '  ' + extra}`); if (!ok) failures++ }

/** A tiny browser: keeps cookies and sends the CSRF token on unsafe requests. */
function browser() {
  const jar = new Map()
  async function call(method, path, body) {
    const headers = { Accept: 'application/json' }
    if (jar.size) headers.Cookie = [...jar].map(([k, v]) => `${k}=${v}`).join('; ')
    if (method !== 'GET') {
      if (!jar.has('XSRF-TOKEN')) await call('GET', '/auth/csrf')
      headers.Cookie = [...jar].map(([k, v]) => `${k}=${v}`).join('; ')
      headers['X-XSRF-TOKEN'] = jar.get('XSRF-TOKEN')
    }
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
  return { get: (p) => call('GET', p), post: (p, b = {}) => call('POST', p, b), patch: (p, b) => call('PATCH', p, b), put: (p, b) => call('PUT', p, b) }
}

// Letters only: a long number in a name would be rejected as a phone number.
const stamp = Array.from({ length: 8 }, () => String.fromCharCode(97 + Math.floor(Math.random() * 26))).join('')
const profile = (name) => ({
  displayName: name, primaryCategory: 'Plumber', categories: ['Plumber'], bio: 'Leak repairs and new fittings.',
  experienceYears: 4, state: 'Lagos', baseArea: 'Yaba', serviceAreas: ['Yaba', 'Surulere'], availability: 'Available today',
  phone: '08031234567',
  services: [{ category: 'Plumber', name: 'Leak repair', description: 'Fix a leaking pipe.', pricingType: 'starting', priceKobo: 1500000 }],
})

const anon = browser()
const cats = await anon.get('/categories')
check('categories: only the 5 launch services', cats.status === 200 && cats.json.length === 5, cats.text.slice(0, 200))

const demo = await anon.get('/providers?size=50')
check('search lists the 12 seeded demo artisans', demo.status === 200 && demo.json.items.filter((p) => p.demo).length === 12, demo.text.slice(0, 200))
check('public search has no phone/email/owner', !/"(phone|email|ownerAccountId)"/.test(demo.text))

const ada = browser(), bayo = browser()
for (const [b, n] of [[ada, 'ada'], [bayo, 'bayo']]) {
  const r = await b.post('/auth/register', { fullName: n, email: `${n}.${stamp}@example.test`, password: 'correct horse 1', intent: 'provider' })
  const l = await b.post('/auth/login', { email: `${n}.${stamp}@example.test`, password: 'correct horse 1' })
  check(`${n} registers and logs in`, r.status === 201 && l.status === 200, `${r.status}/${l.status}`)
}

const created = await ada.post('/providers', profile(`Ada Plumbing ${stamp}`))
const id = created.json?.id
check('ada creates a profile (unpublished)', created.status === 201 && created.json.published === false, created.text.slice(0, 200))
check('unpublished profile not in search', !(await anon.get(`/providers?q=${stamp}`)).text.includes(id))
check('unpublished profile 404 by link', (await anon.get(`/providers/${id}`)).status === 404)

check('bayo cannot edit ada\'s profile', (await bayo.patch(`/providers/${id}`, { bio: 'hijacked' })).status === 403)
check('bayo cannot publish ada\'s profile', (await bayo.post(`/providers/${id}/publication`, { published: true })).status === 403)
check('ada cannot verify herself', (await ada.put(`/admin/providers/${id}/verification`, { idChecked: true })).status === 403)

check('ada publishes', (await ada.post(`/providers/${id}/publication`, { published: true })).status === 200)
const pub = await anon.get(`/providers/${id}`)
check('published profile visible, without phone', pub.status === 200 && !('phone' in pub.json) && !('ownerAccountId' in pub.json), pub.text.slice(0, 200))
check('published profile found in search', (await anon.get(`/providers?q=${stamp}&category=Plumber&area=Surulere`)).text.includes(id))
check('owner still sees own phone', (await ada.get('/me/provider')).json?.phone === '08031234567')

console.log(failures ? `\n${failures} check(s) failed` : '\nAll checks passed')
process.exit(failures ? 1 : 0)
