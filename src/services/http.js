// Small JSON client for the Spring Boot API (all paths are relative to /api/v1).
//
// - credentials: 'include' sends the HttpOnly SESSION cookie with every call.
// - CSRF: the token is kept in memory (never in localStorage). It is fetched
//   from GET /auth/csrf before the first POST/PUT/PATCH/DELETE and sent in the
//   header the server names (X-XSRF-TOKEN). Call clearCsrfToken() after login
//   and logout, because the server replaces the token then.
// - Errors: every failure becomes an HttpError with the server's `code`,
//   a readable message and per-field problems. Nothing is retried
//   automatically, so a POST is never sent twice by accident.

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

async function send(method, path, body) {
  const headers = { Accept: 'application/json' }
  if (body !== undefined) headers['Content-Type'] = 'application/json'
  const unsafe = !['GET', 'HEAD', 'OPTIONS'].includes(method)
  if (unsafe) {
    const token = csrf || await loadCsrfToken()
    headers[token.headerName] = token.token
  }
  let response
  try {
    response = await fetch(API_BASE + path, { method, headers, credentials: 'include', body: body === undefined ? undefined : JSON.stringify(body) })
  } catch {
    throw new HttpError(0, null, 'Cannot reach Service Hub. Check your internet connection and try again.')
  }
  if (response.status === 204) return null
  const isJson = (response.headers.get('Content-Type') || '').includes('json')
  const data = isJson ? await response.json().catch(() => null) : null
  if (!response.ok) {
    // An expired or rotated token: forget it so the next action fetches a fresh one.
    if (data?.code === 'CSRF_INVALID') clearCsrfToken()
    throw new HttpError(response.status, data, response.status >= 500 ? 'Something went wrong on our side. Try again in a moment.' : 'The request could not be completed.')
  }
  return data
}

export const http = {
  get: (path) => send('GET', path),
  post: (path, body) => send('POST', path, body ?? {}),
}
