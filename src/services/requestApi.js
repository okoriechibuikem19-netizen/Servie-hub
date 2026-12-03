// Free requests through the Spring Boot API (used when VITE_USE_MOCK=false).
// api.js calls these instead of its localStorage versions.
//
// The server answers with one of two shapes:
// - the customer's own view (their whole submission + the artisan's public profile)
// - the artisan's locked view (no customer name, phone, email or address)
// fromCustomerView()/fromArtisanView() turn them into the booking shape the
// pages already use, converting kobo to naira.
import { fromApi as providerFromApi } from './providerApi.js'
import { http } from './http.js'

const toNaira = (kobo) => (kobo == null ? null : kobo / 100)
const toKobo = (naira) => (naira == null || naira === '' ? null : Math.round(Number(naira) * 100))

function fee(dto) {
  const value = dto.connectionFee
  return value ? { amount: toNaira(value.amountKobo), currency: value.currency, illustrative: value.illustrative, enabled: true, demoMode: Boolean(value.demoMode) } : undefined
}

/** Fields both views share. */
function common(dto) {
  return {
    id: dto.id,
    providerId: dto.providerId,
    service: dto.service,
    serviceCategory: dto.serviceCategory,
    answers: dto.answers || {},
    description: dto.description,
    state: dto.state,
    area: dto.area,
    date: dto.date || '',
    time: dto.time || '',
    budget: toNaira(dto.budgetKobo),
    status: dto.status,
    jobStatus: dto.jobStatus,
    connection: dto.connection || { state: 'unpaid' },
    communicationAvailable: Boolean(dto.communicationAvailable),
    connectionFee: fee(dto),
    createdAt: dto.createdAt,
    updatedAt: dto.updatedAt,
    respondedAt: dto.respondedAt,
  }
}

export function fromCustomerView(dto) {
  const provider = dto.provider ? providerFromApi(dto.provider) : null
  const service = provider?.services.find((item) => item.name === dto.service && item.category === dto.serviceCategory)
  return {
    ...common(dto),
    provider,
    providerName: dto.providerName,
    address: dto.address,
    customerName: dto.customerName,
    phone: dto.phone,
    email: dto.email,
    servicePrice: service?.pricingType === 'quote' ? null : service?.price ?? null,
    pricingType: service?.pricingType,
    cancelledAt: dto.cancelledAt,
    messages: [],
  }
}

/** The artisan's locked view: nothing private exists in it to show. */
export function fromArtisanView(dto) {
  return common(dto)
}

// A retried submission (e.g. the network dropped) must reuse its key so the
// server returns the first request instead of creating a second one. A key is
// forgotten once that submission succeeds, so a deliberate new request gets a new key.
const pendingKeys = new Map()

export async function createRequest(payload) {
  const body = {
    providerId: payload.providerId,
    serviceId: payload.serviceId,
    service: payload.service,
    serviceCategory: payload.serviceCategory,
    answers: Object.fromEntries(Object.entries(payload.answers || {}).filter(([, value]) => String(value ?? '').trim() !== '').map(([key, value]) => [key, String(value)])),
    state: payload.state,
    area: payload.area,
    address: payload.address,
    date: payload.date || '',
    time: payload.time || '',
    budgetKobo: toKobo(payload.budget),
    customerName: payload.customerName,
    phone: payload.phone,
    email: payload.email || null,
  }
  const fingerprint = JSON.stringify(body)
  if (!pendingKeys.has(fingerprint)) pendingKeys.set(fingerprint, crypto.randomUUID())
  const created = await http.post('/requests', body, { headers: { 'Idempotency-Key': pendingKeys.get(fingerprint) } })
  pendingKeys.delete(fingerprint)
  return fromCustomerView(created)
}

export async function getRequests() {
  return (await http.get('/requests')).map(fromCustomerView)
}

/** The customer's own request, or null if it does not exist / is not theirs (the server answers 404 for both). */
export async function getRequest(id) {
  try {
    return fromCustomerView(await http.get(`/requests/${encodeURIComponent(id)}`))
  }
  catch (error) {
    if (error.status === 404) return null
    throw error
  }
}

export async function getProviderRequests(providerId) {
  return (await http.get(`/providers/${encodeURIComponent(providerId)}/requests`)).map(fromArtisanView)
}

export async function respondToRequest(requestId, response) {
  return fromArtisanView(await http.post(`/requests/${encodeURIComponent(requestId)}/provider-response`, { response }))
}

export async function cancelRequest(requestId) {
  return fromCustomerView(await http.post(`/requests/${encodeURIComponent(requestId)}/cancel`))
}

// ----- paying the connection fee (stage 4) ------------------------------------
// The browser never says "paid". It starts a checkout, the gateway (simulated or
// Paystack) takes the payment, and the server verifies it with the gateway.

/** Start or resume a checkout. Returns { reference, checkoutUrl, demoMode, amount }. */
export async function startCheckout(requestId) {
  const pending = `checkout:${requestId}`
  if (!pendingKeys.has(pending)) pendingKeys.set(pending, crypto.randomUUID())
  const result = await http.post(`/requests/${encodeURIComponent(requestId)}/payment-checkout`, {}, { headers: { 'Idempotency-Key': pendingKeys.get(pending) } })
  pendingKeys.delete(pending)
  return { reference: result.reference, checkoutUrl: result.checkoutUrl, demoMode: result.demoMode, amount: toNaira(result.amountKobo), currency: result.currency }
}

/** The demo checkout page's details (simulated gateway only). */
export async function getDemoCheckout(reference) {
  const data = await http.get(`/demo-checkout/${encodeURIComponent(reference)}`)
  return { ...data, amount: toNaira(data.amountKobo) }
}

/** "Simulate success / failure" on the demo page; the server then verifies like a real payment. */
export async function completeDemoCheckout(reference, success) {
  return http.post(`/demo-checkout/${encodeURIComponent(reference)}/outcome`, { outcome: success ? 'success' : 'failure' })
}

/** After returning from the gateway: ask the server to check the payment. */
export async function verifyPayment(reference) {
  return http.post(`/payments/${encodeURIComponent(reference)}/verify`)
}

// ----- after connecting (stage 5) ---------------------------------------------
// The server checks on every call that you are the paid pair.

/** The other person's name and phone (the artisan also gets the customer's email and address). */
export async function getContact(requestId) {
  return http.get(`/requests/${encodeURIComponent(requestId)}/contact`)
}

const toMessage = (item) => ({ id: item.id, role: item.role, body: item.body, mine: item.mine, createdAt: item.createdAt })

export async function getMessages(requestId) {
  return (await http.get(`/requests/${encodeURIComponent(requestId)}/messages`)).map(toMessage)
}

/** clientMessageId lets a resend after a network error be stored only once. */
export async function sendMessage(requestId, text, clientMessageId = crypto.randomUUID()) {
  return (await http.post(`/requests/${encodeURIComponent(requestId)}/messages`, { body: text, clientMessageId })).map(toMessage)
}

/** Artisan only: accepted → in_progress → completed. */
export async function setJobStatus(requestId, status) {
  return http.patch(`/requests/${encodeURIComponent(requestId)}/job-status`, { status })
}

// ----- support, refunds and contact (stage 6) ----------------------------------

/** The paid customer asks for a review ("the artisan never engaged"). */
export async function openSupport(requestId, reason) {
  return http.post(`/requests/${encodeURIComponent(requestId)}/support`, { reason })
}

/** Contact us: the server stores it first, then emails the support team. */
export async function submitContact(values) {
  return http.post('/contact', { name: values.name, email: values.email, message: values.message, requestId: values.requestId || null, website: values.website || '' })
}

// Staff only (the server answers 403 to everyone else).
export const getSupportQueue = () => http.get('/admin/support')
export const decideCase = (caseId, decision, note) => http.post(`/admin/support/${encodeURIComponent(caseId)}/decision`, { decision, note })
export const refundOrder = (orderId) => http.post(`/admin/orders/${encodeURIComponent(orderId)}/refund`)
export const checkRefund = (orderId) => http.post(`/admin/orders/${encodeURIComponent(orderId)}/refund/check`)

// ----- /admin area (staff only; the server checks the ADMIN role on every call) ------
export const getAdminArtisans = (filter = 'all', q = '') => http.get(`/admin/providers?filter=${encodeURIComponent(filter)}&q=${encodeURIComponent(q)}`)
export const setArtisanVerification = (id, checks) => http.put(`/admin/providers/${encodeURIComponent(id)}/verification`, checks)
export const setArtisanPublished = (id, published, reason) => http.post(`/admin/providers/${encodeURIComponent(id)}/publication`, { published, reason })
export const getContactMessages = (status = 'open') => http.get(`/admin/contact?status=${encodeURIComponent(status)}`)
export const markContactHandled = (id) => http.post(`/admin/contact/${encodeURIComponent(id)}/handled`)
export const getAdminStats = (weeks = 8) => http.get(`/admin/stats?weeks=${weeks}`)
export const getAuditTrail = (limit = 30) => http.get(`/admin/audit?limit=${limit}`)
export const getServerFee = () => http.get('/connection-fee')

// ----- stage 7: staff two-step login and photo review ---------------------------------
export const getMfaStatus = () => http.get('/admin/mfa')
export const startMfaSetup = () => http.post('/admin/mfa/setup')
export const enableMfa = (code) => http.post('/admin/mfa/enable', { code })
export const verifyMfa = (code) => http.post('/admin/mfa/verify', { code })
export const getPhotosForReview = (status = 'unreviewed') => http.get(`/admin/work-images?status=${encodeURIComponent(status)}`)
export const moderatePhoto = (id, decision, reason) => http.post(`/admin/work-images/${encodeURIComponent(id)}/moderation`, { decision, reason })

// ----- reviews -------------------------------------------------------------------------
/** The review on one of my requests, or null. */
export async function getRequestReview(requestId) {
  try { return await http.get(`/requests/${encodeURIComponent(requestId)}/review`) }
  catch (error) { if (error.status === 404) return null; throw error }
}
export const createReview = (requestId, rating, comment) => http.post(`/requests/${encodeURIComponent(requestId)}/review`, { rating, comment })
export const replyToReview = (reviewId, text) => http.post(`/reviews/${encodeURIComponent(reviewId)}/reply`, { text })
export const getProviderReviews = (providerId) => http.get(`/providers/${encodeURIComponent(providerId)}/reviews`)
export const getReviewsForStaff = (status = 'visible') => http.get(`/admin/reviews?status=${encodeURIComponent(status)}`)
export const setReviewHidden = (id, hidden, reason) => http.post(`/admin/reviews/${encodeURIComponent(id)}/visibility`, { hidden, reason })
