import assert from 'node:assert/strict'
import { beforeEach, test } from 'node:test'
import * as auth from '../src/services/auth.js'
import * as api from '../src/services/api.js'
import { enabledCategories } from '../src/data/serviceConfig.js'
import { getRequestFields } from '../src/data/categories.js'
Object.defineProperty(globalThis, 'navigator', { value: {}, configurable: true })
const stored = new Map()
const sessions = new Map()
const storage = (map) => ({ getItem: (key) => map.get(key) ?? null, setItem: (key, value) => map.set(key, value), removeItem: (key) => map.delete(key) })
globalThis.window = { localStorage: storage(stored), sessionStorage: storage(sessions), setTimeout: (fn) => fn() }
beforeEach(() => { stored.clear(); sessions.clear() })
const password = 'DemoPass123'
async function account(email, intent = 'customer', fullName = 'Maxwell Obi') {
  const user = await auth.register({ fullName, email, password, confirmation: password, intent })
  await auth.login({ email, password })
  return user
}
const login = (email) => auth.login({ email, password })
const SOLAR = 'Solar check-up & repair'
const ELECTRICIAN = 'Electrician'
async function tutor(email = 'tutor@example.com') {
  const owner = await account(email, 'provider', 'Tutor Example')
  const profile = await api.createProvider({ phone: '08019998888', displayName: 'Demo Electrical Works', category: ELECTRICIAN, introduction: 'Wiring, sockets and fault finding', state: 'Lagos', baseArea: 'Yaba', services: [{ category: ELECTRICIAN, name: 'Fault finding visit', description: 'Trace a tripping breaker or dead socket', pricingType: 'fixed', price: 8000 }] })
  await api.publishProvider(profile.id)
  return { owner, profile }
}
const payload = (providerId) => ({ providerId, service: 'Fault finding visit', serviceCategory: ELECTRICIAN, customerName: 'Maxwell Obi', phone: '08012345678', email: 'maxwell@example.com', address: '17 Private Street', state: 'Lagos', area: 'Yaba', description: 'Sockets for Maxwell Obi. Email maxwell@example.com.', answers: { attention: 'Kitchen sockets stopped working', urgent: 'No', date: '2026-12-10' } })
// Seeded demo providers are still solar technicians until the demo data is replaced.
const seedPayload = (providerId) => ({ ...payload(providerId), service: 'Solar health check', serviceCategory: SOLAR, answers: { issue: 'Batteries drain by midnight', systemType: 'Panels, inverter and batteries', safetyConcern: 'No', date: '2026-12-10' } })

test('registration validation, case-insensitive duplicates, generic login errors and session persistence', async () => {
  await assert.rejects(auth.register({ fullName: '', email: 'bad' }), /full name/)
  await assert.rejects(auth.register({ fullName: 'Test User', email: 'test@example.com', password: 'short', confirmation: 'short', intent: 'customer' }), /8–128/)
  await assert.rejects(auth.register({ fullName: 'Test User', email: 'test@example.com', password, confirmation: 'different', intent: 'customer' }), /match/)
  const values = { fullName: 'Maxwell Obi', email: 'Maxwell@Example.com', password, confirmation: password, intent: 'customer' }
  const user = await auth.register(values)
  assert.equal(auth.getCurrentUser(), null)
  await assert.rejects(auth.register({ ...values, email: 'MAXWELL@example.COM' }), /already registered/)
  const raw = stored.get('service-hub-accounts-v1')
  assert.equal(raw.includes(password), false)
  assert.equal(JSON.parse(raw)[0].salt.length, 32)
  assert.equal(JSON.parse(raw)[0].passwordHash.length, 64)
  assert.deepEqual(await login('maxwell@example.com'), user)
  const refreshed = await import('../src/services/auth.js?refresh')
  assert.equal(refreshed.getCurrentUser().id, user.id)
  const errors = []
  for (const email of ['maxwell@example.com', 'missing@example.com']) {
    try { await auth.login({ email, password: 'wrong123' }) } catch (error) { errors.push(error.message) }
  }
  assert.equal(errors[0], errors[1])
  auth.logout()
  assert.equal(auth.getCurrentUser(), null)
  assert.equal(sessions.size, 0)
  await assert.rejects(api.getBookings(), /Log in/)
})

test('owned requests, safe previews, free availability, paid communication and independent accounts', async () => {
  const { profile } = await tutor()
  const customer = await account('maxwell@example.com')
  const item = await api.createBooking({ ...payload(profile.id), customerId: 'forged' })
  assert.equal(item.customerId, customer.id)
  assert.equal(item.status, 'pending')
  await assert.rejects(api.getRequestContact(item.id, { role: 'customer' }), /only after/)
  await assert.rejects(api.getProviderRequests(profile.id), /another account/)
  await login('tutor@example.com')
  const preview = (await api.getProviderRequests(profile.id))[0]
  assert.equal(preview.answers.attention, 'Kitchen sockets stopped working')
  for (const key of ['customerName', 'phone', 'email', 'address', 'messages']) assert.equal(key in preview, false)
  assert.equal(JSON.stringify(preview).includes('maxwell@example.com'), false)
  await api.respondToRequest(profile.id, item.id, 'available')
  await assert.rejects(api.getRequestMessages(item.id, { role: 'provider', providerId: profile.id }), /not available/)
  await login('maxwell@example.com')
  assert.equal((await api.getBooking(item.id)).connectionFee.amount, 1000)
  assert.equal((await api.getBooking(item.id)).communicationAvailable, false)
  // Paying twice at the same moment confirms once and keeps the first timestamp.
  const paid = await Promise.all([api.simulateConnectionPayment(item.id), api.simulateConnectionPayment(item.id)])
  assert.equal(paid.filter((result) => result.newlyConfirmed).length, 1)
  const timestamp = paid[0].request.connection.confirmedAt
  assert.equal((await api.simulateConnectionPayment(item.id)).request.connection.confirmedAt, timestamp)
  await api.sendRequestMessage(item.id, { role: 'customer' }, 'Can we discuss the lesson?')
  await login('tutor@example.com')
  assert.equal((await api.getRequestContact(item.id, { role: 'provider', providerId: profile.id })).phone, '08012345678')
  assert.equal((await api.getRequestMessages(item.id, { role: 'provider', providerId: profile.id })).length, 1)
  await account('second@example.com', 'customer', 'Ada Example')
  assert.deepEqual(await api.getBookings(), [])
  await assert.rejects(api.getBooking(item.id), /another customer/)
  await assert.rejects(api.getBookings({ customerId: customer.id }), /another customer/)
  await assert.rejects(api.getRequestContact(item.id, { role: 'customer', customerId: customer.id }), /another customer/)
  await assert.rejects(api.updateProvider(profile.id, { bio: 'Hijack' }), /another account/)
  assert.equal(await api.getOwnedProvider(), null)
  auth.logout()
  assert.ok((await api.getProviders()).length > 0)
  await assert.rejects(api.createBooking(payload(profile.id)), /Log in/)
})

test('provider ownership, public redaction, draft privacy and customer-to-provider progression', async () => {
  const { profile } = await tutor()
  await api.publishProvider(profile.id, false)
  await account('second@example.com')
  assert.equal(await api.getProvider(profile.id, { includeUnpublished: true }), null)
  assert.equal((await api.getProviders({ includeUnpublished: true })).some((item) => item.id === profile.id), false)
  const second = await api.createProvider({ phone: '08012223333', category: 'Plumber', introduction: 'Leak repairs', baseArea: 'Wuse', state: 'FCT', services: [{ category: 'Plumber', name: 'Leak repair', description: 'Fix a leaking pipe', pricingType: 'quote' }] })
  assert.equal(second.ownerAccountId, auth.getCurrentUser().id)
  await assert.rejects(api.createProvider({}), /already have/)
  await assert.rejects(api.updateProvider('p-emeka', { bio: 'Impersonate' }), /another account/)
  await assert.rejects(api.updateProvider(profile.id, {}), /another account/)
  await login('tutor@example.com')
  await api.updateProvider(profile.id, { ownerAccountId: 'forged', bio: 'Maths lessons. Email tutor@example.com or call 08019998888.' })
  assert.equal((await api.getOwnedProvider()).ownerAccountId, auth.getCurrentUser().id)
  await api.publishProvider(profile.id)
  const publicProfile = await api.getProvider(profile.id)
  for (const key of ['email', 'phone', 'fullName', 'ownerAccountId']) assert.equal(key in publicProfile, false)
  assert.equal(JSON.stringify(publicProfile).includes('tutor@example.com'), false)
})

test('decline, cancellation, failed save and genuine job/support states remain separate', async () => {
  const { profile } = await tutor()
  await account('maxwell@example.com')
  const declined = await api.createBooking(payload(profile.id))
  await login('tutor@example.com')
  await api.respondToRequest(profile.id, declined.id, 'declined')
  await login('maxwell@example.com')
  await assert.rejects(api.simulateConnectionPayment(declined.id), /must be available/)
  const cancelled = await api.createBooking(payload(profile.id))
  await api.updateBookingStatus(cancelled.id, 'cancelled')
  const item = await api.createBooking(payload(profile.id))
  await login('tutor@example.com')
  await assert.rejects(api.respondToRequest(profile.id, cancelled.id, 'available'), /already received/)
  await assert.rejects(api.updateBookingStatus(item.id, 'accepted', { providerId: profile.id }), /not available/)
  await api.respondToRequest(profile.id, item.id, 'available')
  await login('maxwell@example.com')
  const save = window.localStorage.setItem
  window.localStorage.setItem = () => { throw Error('Storage blocked') }
  await assert.rejects(api.simulateConnectionPayment(item.id), /could not be saved/)
  window.localStorage.setItem = save
  assert.equal((await api.getBooking(item.id)).communicationAvailable, false)
  await api.simulateConnectionPayment(item.id)
  await api.requestConnectionRefund(item.id, 'The provider has not replied.')
  assert.equal((await api.getBooking(item.id)).support.state, 'local_review_required')
  await login('tutor@example.com')
  for (const status of ['accepted', 'in_progress', 'completed']) await api.updateBookingStatus(item.id, status, { providerId: profile.id })
  await login('maxwell@example.com')
  assert.equal((await api.getBooking(item.id)).jobStatus, 'completed')
})

test('contact form remains honest and reset retains account identity and booking history', async () => {
  await assert.rejects(api.submitContactMessage({}), /valid email/)
  assert.deepEqual(await api.submitContactMessage({ name: 'Visitor', email: 'visitor@example.com', message: 'Please explain how this works.' }), { savedLocally: true, delivered: false })
  await account('maxwell@example.com')
  const item = await api.createBooking(seedPayload('p-emeka'))
  const accountId = auth.getCurrentUser().id
  await api.resetDemoData()
  assert.equal(auth.getCurrentUser().id, accountId)
  assert.equal((await api.getBooking(item.id)).customerId, accountId)
})

test('seeded provider demo supports owned requests and communication without exposing other accounts', async () => {
  const first = await account('maxwell@example.com')
  const item = await api.createBooking(seedPayload('p-emeka'))
  await assert.rejects(api.getProviderRequests('p-emeka'), /another account/)
  api.selectDemoProvider('p-emeka')
  assert.ok((await api.getProviderRequests('p-emeka')).some((record) => record.id === item.id))
  await api.respondToRequest('p-emeka', item.id, 'available')
  await assert.rejects(api.getRequestContact(item.id, { role: 'provider', providerId: 'p-emeka' }), /only after/)
  await api.simulateConnectionPayment(item.id)
  await api.sendRequestMessage(item.id, { role: 'provider', providerId: 'p-emeka' }, 'Let us discuss the lesson.')
  assert.equal((await api.getRequestContact(item.id, { role: 'provider', providerId: 'p-emeka' })).phone, '08012345678')
  assert.equal((await api.getRequestMessages(item.id, { role: 'customer' })).length, 1)
  await assert.rejects(api.updateProvider('p-emeka', { bio: 'Edit demo seed' }), /another account/)
  const refreshed = await import('../src/services/api.js?demoRefresh')
  assert.ok((await refreshed.getProviderRequests('p-emeka')).some((record) => record.id === item.id))
  await account('second@example.com')
  await assert.rejects(api.getProviderRequests('p-emeka'), /another account/)
  api.selectDemoProvider('p-emeka')
  assert.equal((await api.getProviderRequests('p-emeka')).some((record) => record.id === item.id), false)
  await assert.rejects(api.respondToRequest('p-emeka', item.id, 'available'), /another customer/)
  await assert.rejects(api.getRequestContact(item.id, { role: 'provider', providerId: 'p-emeka' }), /another customer/)
  assert.throws(() => api.selectDemoProvider('provider-custom'), /seeded/)
  auth.logout()
  assert.equal(sessions.has('service-hub-demo-provider'), false)
  assert.notEqual(first.id, undefined)
})

test('only enabled categories are listed or accepted for new providers', async () => {
  const listed = await api.getProviders()
  assert.ok(listed.every((provider) => (provider.categories || [provider.category]).some((category) => enabledCategories.includes(category))))
  await account('caterer@example.com', 'provider')
  await assert.rejects(api.createProvider({ phone: '08012223333', category: 'Caterer', introduction: 'Event meals', baseArea: 'Yaba', state: 'Lagos', services: [{ category: 'Caterer', name: 'Meal service', description: 'Event menu', pricingType: 'quote' }] }), /not open/)
  await assert.rejects(api.createProvider({ phone: '08012223333', category: SOLAR, introduction: 'Inverter checks', baseArea: 'Yaba', state: 'Lagos', services: [{ category: SOLAR, name: 'Solar health check', description: 'Panels and batteries', pricingType: 'fixed', price: 15000 }] }), /not open/)
})

// Valid answers for any category's request questions, so seed tests do not depend on which services exist.
function answersFor(category) {
  return Object.fromEntries(getRequestFields(category).filter((field) => field.required).map((field) => [field.key, field.type === 'select' ? field.options[0] : field.type === 'date' ? '2026-12-10' : field.type === 'number' ? 1 : 'Test detail']))
}

test('seeded providers are fictional demo listings with no invented contact details', async () => {
  const seeds = (await (async () => { await account('maxwell@example.com'); return api.getDemoProviders() })())
  assert.ok(seeds.length > 0)
  for (const provider of seeds) {
    assert.equal(provider.isDemoAccount, true)
    assert.equal(provider.state, 'Lagos')
    assert.equal(provider.rating, null)
    const service = provider.services[0]
    const category = service.category || provider.category
    const request = await api.createBooking({ ...payload(provider.id), service: service.name, serviceCategory: category, answers: answersFor(category) })
    api.selectDemoProvider(provider.id)
    await api.respondToRequest(provider.id, request.id, 'available')
    await api.simulateConnectionPayment(request.id)
    const contact = await api.getRequestContact(request.id, { role: 'customer' })
    assert.equal(contact.phone, '')
    assert.equal(contact.email, '')
  }
})
