import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { useAuth } from '../context/authState.js'
import { USE_MOCK } from '../services/auth.js'
import { forgotPassword, resetPassword, verifyEmail } from '../services/accountApi.js'

const mockNote = <p className="notice">Password reset and email confirmation need the real backend (VITE_USE_MOCK=false).</p>

/**
 * Reads ?token=… once and removes it from the address bar straight away, so
 * the token doesn't stay in browser history or get sent onward as a referrer.
 */
function useLinkToken() {
  const [params] = useSearchParams()
  const [token] = useState(() => params.get('token') || '')
  useEffect(() => { if (params.get('token')) window.history.replaceState(null, '', window.location.pathname) }, [params])
  return token
}

export function ForgotPasswordPage() {
  const [email, setEmail] = useState('')
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function submit(event) {
    event.preventDefault(); setBusy(true); setError('')
    try { setMessage((await forgotPassword(email)).message) } catch (problem) { setError(problem.message) } finally { setBusy(false) }
  }
  return <main className="page-shell auth-page account-page"><section className="panel auth-card">
    <h1>Forgot your password?</h1>
    {USE_MOCK ? mockNote : message ? <p className="notice notice-success" role="status">{message}</p> : <form onSubmit={submit} noValidate>
      <p className="form-help">Enter the email you registered with. We&apos;ll send a link to choose a new password.</p>
      <label className="form-field"><span className="field-label">Email address</span><input type="email" autoComplete="email" value={email} onChange={(event) => setEmail(event.target.value)} required /></label>
      <button className="button button-primary button-block" disabled={busy || !email.includes('@')}>{busy ? 'Sending…' : 'Send reset link'}</button>
      {error && <p role="alert" className="small-error">{error}</p>}
    </form>}
    <p className="auth-switch"><Link to="/login">Back to log in</Link></p>
  </section></main>
}

export function ResetPasswordPage() {
  const token = useLinkToken()
  const navigate = useNavigate()
  const { retry } = useAuth()
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  async function submit(event) {
    event.preventDefault(); setBusy(true); setError('')
    // The server ended every session; re-check so this page forgets the old login too.
    try { await resetPassword(token, password); await retry?.(); navigate('/login', { replace: true, state: { message: 'Your password has been changed. Log in with the new one.' } }) }
    catch (problem) { setError(problem.fieldErrors?.token || problem.fieldErrors?.password || problem.message) }
    finally { setBusy(false) }
  }
  return <main className="page-shell auth-page account-page"><section className="panel auth-card">
    <h1>Choose a new password</h1>
    {USE_MOCK ? mockNote : !token ? <p className="notice notice-error">This page needs the link from your email. <Link to="/forgot-password">Ask for a new link</Link>.</p>
      : <form onSubmit={submit} noValidate>
        <label className="form-field"><span className="field-label">New password</span><input type="password" autoComplete="new-password" value={password} onChange={(event) => setPassword(event.target.value)} minLength={8} maxLength={72} required /></label>
        <p className="form-help">8 to 72 characters, with at least one letter and one number. You&apos;ll be signed out on every device.</p>
        <button className="button button-primary button-block" disabled={busy || password.length < 8}>{busy ? 'Saving…' : 'Save new password'}</button>
        {error && <p role="alert" className="small-error">{error} {/expired|invalid|used/i.test(error) && <Link to="/forgot-password">Ask for a new link</Link>}</p>}
      </form>}
  </section></main>
}

export function VerifyEmailPage() {
  const token = useLinkToken()
  const { retry, loading } = useAuth()
  const [state, setState] = useState(token ? 'checking' : 'missing')
  const [message, setMessage] = useState('')
  const sent = useRef(false)
  useEffect(() => {
    // Wait for the login check: the layout remounts this page once the user is
    // known, and a second copy would spend the single-use link a second time.
    if (USE_MOCK || !token || loading || sent.current) return
    sent.current = true // one attempt: the link works once
    verifyEmail(token).then((result) => { setState('done'); setMessage(result.message); retry?.() })
      .catch((problem) => { setState('failed'); setMessage(problem.fieldErrors?.token || problem.message) })
  }, [token, retry, loading])
  return <main className="page-shell auth-page account-page"><section className="panel auth-card">
    <h1>Confirm your email</h1>
    {USE_MOCK ? mockNote
      : state === 'checking' ? <p role="status">Checking your link…</p>
      : state === 'done' ? <><p className="notice notice-success" role="status">{message}</p><Link className="button button-primary" to="/providers">Find an artisan</Link></>
      : <p className="notice notice-error" role="alert">{state === 'missing' ? 'This page needs the link from your email.' : message} Log in and use “Send a new link” at the top of the page.</p>}
  </section></main>
}
