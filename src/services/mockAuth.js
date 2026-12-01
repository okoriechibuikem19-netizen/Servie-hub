// MOCK auth (VITE_USE_MOCK is not "false"): accounts live in this browser's
// localStorage with PBKDF2 password hashes. Demo only; not real security.
// The real implementation is in auth.js and talks to Spring Boot.
const ACCOUNTS_KEY = 'service-hub-accounts-v1'
const SESSION_KEY = 'service-hub-session-v1'
const ITERATIONS = 210000
const publicUser = ({ id, fullName, email, intent }) => ({ id, fullName, email, intent })
const bytesToHex = (bytes) => Array.from(bytes, (value) => value.toString(16).padStart(2, '0')).join('')
function accounts() {
  const value = JSON.parse(window.localStorage.getItem(ACCOUNTS_KEY) || '[]')
  if (!Array.isArray(value)) throw new Error('Account storage could not be read.')
  return value
}
function notify() { window.dispatchEvent?.(new Event('service-hub-auth-changed')) }
async function derive(password, salt, iterations = ITERATIONS) {
  if (!globalThis.crypto?.subtle) throw new Error('Use localhost or HTTPS to enable account creation.')
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(password), 'PBKDF2', false, ['deriveBits'])
  const saltBytes = Uint8Array.from(salt.match(/.{2}/g), (value) => Number.parseInt(value, 16))
  return bytesToHex(new Uint8Array(await crypto.subtle.deriveBits({ name: 'PBKDF2', salt: saltBytes, iterations, hash: 'SHA-256' }, key, 256)))
}
export function getCurrentUser() {
  try {
    const session = JSON.parse(window.sessionStorage.getItem(SESSION_KEY) || 'null')
    const account = session && accounts().find((item) => item.id === session.accountId)
    return account ? publicUser(account) : null
  } catch { return null }
}
export function requireCurrentUser() {
  const user = getCurrentUser()
  if (!user) throw new Error('Log in to continue.')
  return user
}
export async function register({ fullName, email, password, confirmation, intent }) {
  const name = String(fullName || '').trim()
  const normalizedEmail = String(email || '').trim().toLowerCase()
  if (name.length < 2 || name.length > 100) throw new Error('Enter your full name (2–100 characters).')
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(normalizedEmail) || normalizedEmail.length > 254) throw new Error('Enter a valid email address.')
  if (typeof password !== 'string' || password.length < 8 || password.length > 72 || !/[a-zA-Z]/.test(password) || !/\d/.test(password)) throw new Error('Use 8–72 characters with at least one letter and one number.')
  if (confirmation !== password) throw new Error('Passwords do not match.')
  if (!['customer', 'provider'].includes(intent)) throw new Error('Choose how you want to use Service Hub.')
  if (accounts().some((item) => item.email === normalizedEmail)) throw new Error('This email is already registered. Log in to your existing account.')
  const salt = bytesToHex(crypto.getRandomValues(new Uint8Array(16)))
  const passwordHash = await derive(password, salt)
  const commit = () => {
    const saved = accounts()
    if (saved.some((item) => item.email === normalizedEmail)) throw new Error('This email is already registered. Log in to your existing account.')
    const account = { id: crypto.randomUUID(), fullName: name, email: normalizedEmail, intent, salt, passwordHash, iterations: ITERATIONS, createdAt: new Date().toISOString() }
    try { window.localStorage.setItem(ACCOUNTS_KEY, JSON.stringify([...saved, account])) } catch { throw new Error('Your account could not be saved. Check browser storage and try again.') }
    return publicUser(account)
  }
  return globalThis.navigator?.locks ? navigator.locks.request('service-hub-register', commit) : commit()
}
export async function login({ email, password }) {
  const normalizedEmail = String(email || '').trim().toLowerCase()
  const account = accounts().find((item) => item.email === normalizedEmail)
  // Derive even for an unknown email; both failures use the same message.
  const candidate = await derive(String(password || ''), account?.salt || '00000000000000000000000000000000', account?.iterations || ITERATIONS)
  if (!account || candidate !== account.passwordHash) throw new Error('Email or password is incorrect. Check your details and try again.')
  try { window.sessionStorage.setItem(SESSION_KEY, JSON.stringify({ accountId: account.id })) } catch { throw new Error('Login could not be saved. Enable browser session storage and try again.') }
  notify()
  return publicUser(account)
}
export async function initializeAuth() {
  return getCurrentUser()
}
export async function logout() {
  window.sessionStorage.removeItem(SESSION_KEY)
  window.sessionStorage.removeItem('service-hub-demo-provider')
  notify()
}
