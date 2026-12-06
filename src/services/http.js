// Small JSON client for the Spring Boot API (all paths are relative to /api/v1).
//
// - credentials: 'include' sends the HttpOnly SESSION cookie with every call.
// - CSRF: the token is kept in memory (never in localStorage). It is fetched
//   from GET /auth/csrf before the first POST/PUT/PATCH/DELETE and sent in the
//   header the server names (X-XSRF-TOKEN). Call clearCsrfToken() after login
//   and logout, because the server replaces the token then.
// - Errors: every failure becomes an HttpError with the server's `code`,
//   a readable message and per-field problems.
// - Waking up: the free backend (Render) sleeps after 15 minutes without
//   visitors, and the first request then takes about a minute. If a request is
//   slow, onServerWaking() listeners are told (the layout shows "Waking up the
//   server, please wait…"), and answers that mean "not awake yet" are retried
//   for up to 2 minutes. Reads (GET) are retried; a change (POST, PATCH…) only
//   when the answer proves our server never saw it, so it is never done twice.

const API_BASE = '/api/v1'
let csrf = null // { token, headerName }

export class HttpError extends Error {
  constructor(status, body, fallbackMessage) {
    const fields = Array.isArray(body?.errors) ? body.errors : []
    super(fields.length ? fields.map((item) => item.message).join(' ') : body?.detail || body?.title || fallbackMessage)
    this.name = 'HttpError'
    this.status = status // 0 means the server could not be reached
    this.code = body?.code || (status === 0 ? 'NETWORK_ERROR' : 'HTTP_ERROR')
    this.fieldErrors = Object.fromEntries(fields.map((item) => [item.field, item.message]))
  }
}

export function clearCsrfToken() {
  csrf = null
}

async function loadCsrfToken() {
  const data = await send('GET', '/auth/csrf')
  csrf = { token: data.token, headerName: data.headerName || 'X-XSRF-TOKEN' }
  return csrf
}

const WAKE_NOTICE_AFTER_MS = 4000
const WAKE_GIVE_UP_AFTER_MS = 120000
const wakeListeners = new Set()
let slowRequests = 0

/** listener(true) when a request is slow because the server is waking, listener(false) when all are done. */
export function onServerWaking(listener) {
  wakeListeners.add(listener)
  listener(slowRequests > 0)
  return () => wakeListeners.delete(listener)
}

function countSlow(change) {
  const before = slowRequests > 0
  slowRequests += change
  if (before !== slowRequests > 0) wakeListeners.forEach((listener) => listener(slowRequests > 0))
}

const isJsonResponse = (response) => (response.headers.get('Content-Type') || '').includes('json')
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms))

/**
 * Should this answer be retried because the server is still waking up?
 * Our API always answers JSON (or 204). Anything else came from the hosting
 * in front of it (Render's "starting" page, a proxy error), not from our code.
 */
export function shouldRetryWhileWaking({ method, status, json, networkError, online = true }) {
  const read = method === 'GET' || method === 'HEAD'
  if (networkError) return read && online // a change might have arrived; never send it twice
  if (json) return false // our server answered, so it is awake
  if (status === 503) return true // "service starting": our server never got the request
  if (status >= 200 && status < 300 && status !== 204) return true // a loading page instead of JSON
  return read && (status === 502 || status === 504) // a proxy gave up; repeat only reads
}

async function fetchWhileWaking(url, init) {
  const started = Date.now()
  let slow = false
  const markSlow = () => { if (!slow) { slow = true; countSlow(1) } }
  const timer = setTimeout(markSlow, WAKE_NOTICE_AFTER_MS)
  try {
    for (let attempt = 0; ; attempt += 1) {
      let response = null
      let networkError = null
      try { response = await fetch(url, init) } catch (problem) { networkError = problem }
      const retry = shouldRetryWhileWaking({ method: init.method, status: response?.status, json: response ? isJsonResponse(response) : false,
        networkError, online: typeof navigator === 'undefined' || navigator.onLine !== false })
      if (!retry || Date.now() - started > WAKE_GIVE_UP_AFTER_MS) {
        if (networkError) throw networkError
        return response
      }
      markSlow()
      await pause(Math.min(2000 * 2 ** attempt, 8000))
    }
  } finally {
    clearTimeout(timer)
    if (slow) countSlow(-1)
  }
}

async function send(method, path, body, extraHeaders = {}) {
  const headers = { Accept: 'application/json', ...extraHeaders }
  const isForm = typeof FormData !== 'undefined' && body instanceof FormData
  // For FormData the browser sets the multipart Content-Type (with boundary) itself.
  if (body !== undefined && !isForm) headers['Content-Type'] = 'application/json'
  const unsafe = !['GET', 'HEAD', 'OPTIONS'].includes(method)
  if (unsafe) {
    const token = csrf || await loadCsrfToken()
    headers[token.headerName] = token.token
  }
  let response
  try {
    response = await fetchWhileWaking(API_BASE + path, { method, headers, credentials: 'include', body: body === undefined ? undefined : isForm ? body : JSON.stringify(body) })
  } catch {
    throw new HttpError(0, null, 'Cannot reach Service Hub. Check your internet connection and try again.')
  }
  if (response.status === 204) return null
  const isJson = isJsonResponse(response)
  const data = isJson ? await response.json().catch(() => null) : null
  if (response.ok && !isJson) {
    // Still not our API after 2 minutes (e.g. the hosting's loading page).
    throw new HttpError(503, null, 'The server is still waking up. Please try again in a minute.')
  }
  if (!response.ok) {
    // An expired or rotated token: forget it so the next action fetches a fresh one.
    if (data?.code === 'CSRF_INVALID') clearCsrfToken()
    const waking = !isJson && [502, 503, 504].includes(response.status)
    throw new HttpError(response.status, data, waking ? 'The server is still waking up. Please try again in a minute.'
      : response.status >= 500 ? 'Something went wrong on our side. Try again in a moment.' : 'The request could not be completed.')
  }
  return data
}

export const http = {
  get: (path) => send('GET', path),
  /** options.headers adds headers, e.g. { 'Idempotency-Key': … } */
  post: (path, body, options = {}) => send('POST', path, body ?? {}, options.headers),
  patch: (path, body) => send('PATCH', path, body ?? {}),
  put: (path, body) => send('PUT', path, body ?? {}),
  delete: (path) => send('DELETE', path),
  /** multipart/form-data upload, e.g. a work image in the "file" field */
  upload: (path, formData) => send('POST', path, formData),
}

/** Same-origin URL for a GET the browser loads itself (e.g. an <img> src). */
export const apiUrl = (path) => API_BASE + path
