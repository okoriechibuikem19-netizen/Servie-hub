// Accounts: register, log in, log out, and "who is logged in".
//
// Two implementations behind one set of functions:
// - REAL (VITE_USE_MOCK=false): Spring Boot at /api/v1. The session lives on the
//   server; the browser only holds an HttpOnly cookie. The logged-in user is
//   cached in memory below and refreshed from GET /me when the app starts.
//   Nothing about the session is stored in localStorage or sessionStorage.
// - MOCK (npm run dev by default, or VITE_USE_MOCK=true): mockAuth.js, accounts in
//   localStorage, so the demo works with no backend.
// Production builds (npm run build) use the REAL API unless VITE_USE_MOCK=true is
// set on purpose, so a deployed site can never quietly run on browser-only data.
import * as mock from './mockAuth.js'
import { clearCsrfToken, http, HttpError } from './http.js'

const viteEnv = import.meta.env // undefined when unit tests import this file in plain Node
const env = viteEnv || {}
// Plain Node (unit tests): mock. Vite dev: mock unless VITE_USE_MOCK=false. Vite build: real API unless VITE_USE_MOCK=true.
export const USE_MOCK = viteEnv === undefined || env.VITE_USE_MOCK === 'true' || (Boolean(env.DEV) && env.VITE_USE_MOCK !== 'false')

let currentUser = null

// Only what the UI needs. isAdmin only decides whether to SHOW the Admin link;
// the server checks the ADMIN role on every admin call.
const toUser = (data) => (data ? { id: data.id, fullName: data.fullName, email: data.email, intent: data.intent || 'customer', isAdmin: Array.isArray(data.roles) && data.roles.includes('ADMIN'), emailVerified: data.emailVerified !== false } : null)
function notify() { globalThis.window?.dispatchEvent?.(new Event('service-hub-auth-changed')) }
function setUser(user) { currentUser = user; notify(); return user }

export function getCurrentUser() {
  return USE_MOCK ? mock.getCurrentUser() : currentUser
}

export function requireCurrentUser() {
  const user = getCurrentUser()
  if (!user) throw new Error('Log in to continue.')
  return user
}

/**
 * Run once when the app starts. Asks the server who is logged in.
 * A 401 is normal (signed out). Network and server errors are thrown so the
 * UI can offer "Try again" instead of pretending the user is signed out.
 */
export async function initializeAuth() {
  if (USE_MOCK) return mock.initializeAuth()
  try {
    return setUser(toUser(await http.get('/me')))
  }
  catch (error) {
    if (error instanceof HttpError && error.status === 401) return setUser(null)
    throw error
  }
}

/** Creates the account. Does not log in; the user logs in next, as before. */
export async function register(values) {
  if (USE_MOCK) return mock.register(values)
  // Checked here because the server never sees the confirmation field.
  if (values.confirmation !== values.password) throw new Error('Passwords do not match.')
  const data = await http.post('/auth/register', { fullName: values.fullName, email: values.email, password: values.password, intent: values.intent })
  return toUser(data)
}

export async function login({ email, password }) {
  if (USE_MOCK) return mock.login({ email, password })
  const data = await http.post('/auth/login', { email, password })
  clearCsrfToken() // the server issued a new token at login
  return setUser(toUser(data))
}

/**
 * Ends the server session. If the server cannot be reached, the error is
 * thrown and the user stays logged in here, because the server session would
 * still be valid.
 */
export async function logout() {
  if (USE_MOCK) return mock.logout()
  await http.post('/auth/logout')
  clearCsrfToken()
  globalThis.window?.sessionStorage?.removeItem('service-hub-demo-provider')
  setUser(null)
}
