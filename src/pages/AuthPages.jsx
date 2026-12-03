import { useRef, useState } from 'react'
import { Eye, EyeOff, UserRound, Wrench } from 'lucide-react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../context/authState.js'
import { getOwnedProvider } from '../services/api.js'
import { brand } from '../config/brand.js'
import { AuthChecking } from '../components/RequireAuth.jsx'

function safeDestination(value) { return typeof value === 'string' && value.startsWith('/') && !value.startsWith('//') && !/^\/(login|register)(?:[/?#]|$)/.test(value) ? value : '' }
// Wait for the start-up account check, so a logged-in user is redirected
// instead of briefly seeing the form.
export function RegisterPage() { const { loading } = useAuth(); return loading ? <AuthChecking /> : <AuthForm registering /> }
export function LoginPage() { const { loading } = useAuth(); return loading ? <AuthChecking /> : <AuthForm /> }
function AuthForm({ registering = false }) {
  const { user, register, login } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const [values, setValues] = useState({ fullName: '', email: location.state?.email || '', password: '', confirmation: '', intent: 'customer' })
  const [showPassword, setShowPassword] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const lock = useRef(false)
  const [alreadySignedIn] = useState(() => Boolean(user))
  const from = safeDestination(location.state?.from)
  if (user && alreadySignedIn) return <Navigate to={from || (user.intent === 'provider' ? '/provider' : '/bookings')} replace />
  function change(event) { setValues((current) => ({ ...current, [event.target.name]: event.target.value })); setError('') }
  async function submit(event) {
    event.preventDefault()
    if (lock.current) return
    lock.current = true; setBusy(true); setError('')
    try {
      if (registering) {
        const account = await register(values)
        navigate('/login', { replace: true, state: { message: 'Account created. Log in to continue.', email: account.email, from } })
      } else {
        const account = await login(values)
        const profile = await getOwnedProvider()
        navigate(from || (account.intent === 'provider' ? (profile ? '/provider' : '/join-provider') : '/bookings'), { replace: true })
      }
    } catch (problem) { setError(problem.message || 'Please try again.') }
    finally { lock.current = false; setBusy(false) }
  }
  return <main className="page-shell auth-page"><section className="auth-intro"><h1>{registering ? 'Create an account to request an artisan' : 'Welcome back'}</h1><p>{registering ? 'You need an account to send requests and chat with artisans. Artisans use the same account to receive requests.' : 'Log in to see your requests and messages from artisans.'}</p><Link to="/providers" className="text-link auth-browse">See artisans first</Link></section><section className="panel auth-panel" aria-labelledby="auth-heading"><h2 id="auth-heading">{registering ? 'Create your account' : `Log in to ${brand.name}`}</h2><p className="muted" style={{ margin: 0 }}>{registering ? 'It takes less than a minute.' : 'Use the email and password you registered with.'}</p>{!registering && location.state?.message && <p className="notice" role="status">{location.state.message}</p>}<form onSubmit={submit} aria-busy={busy}>{registering && <fieldset className="auth-intent"><legend>I want to</legend>{[['customer', 'Find an artisan for a job', UserRound], ['provider', 'Receive job requests as an artisan', Wrench]].map(([value, label, Icon]) => <label key={value} className={values.intent === value ? 'selected' : ''}><input type="radio" name="intent" value={value} checked={values.intent === value} onChange={change} /><Icon size={20} aria-hidden="true" /><span>{label}</span></label>)}</fieldset>}{registering && <label className="form-field">Full name<input name="fullName" autoComplete="name" required minLength={2} maxLength={100} value={values.fullName} onChange={change} /></label>}<label className="form-field">Email address<input name="email" type="email" autoComplete="email" required maxLength={254} value={values.email} onChange={change} /></label><label className="form-field">Password<span className="auth-password"><input name="password" type={showPassword ? 'text' : 'password'} autoComplete={registering ? 'new-password' : 'current-password'} required minLength={registering ? 8 : undefined} maxLength={72} value={values.password} onChange={change} aria-describedby={registering ? 'password-help' : undefined} /><button type="button" aria-label={showPassword ? 'Hide password' : 'Show password'} aria-pressed={showPassword} onClick={() => setShowPassword((current) => !current)}>{showPassword ? <EyeOff size={18} /> : <Eye size={18} />}</button></span></label>{registering && <><p className="form-help" id="password-help">Use 8–72 characters, including a letter and a number.</p><label className="form-field">Confirm password<input name="confirmation" type={showPassword ? 'text' : 'password'} autoComplete="new-password" required maxLength={72} value={values.confirmation} onChange={change} /></label></>}{error && <p className="small-error" role="alert">{error}</p>}<button className="button button-primary auth-submit" type="submit" disabled={busy}>{busy ? (registering ? 'Creating account…' : 'Logging in…') : (registering ? 'Create account' : 'Log in')}</button></form>{registering && <p className="form-help">Our <Link to="/terms">Terms</Link> and <Link to="/privacy">Privacy Notice</Link> are drafts under legal review.</p>}{!registering && <p className="auth-switch"><Link to="/forgot-password">Forgot your password?</Link></p>}<p className="auth-switch">{registering ? 'Already have an account?' : `New to ${brand.name}?`} <Link to={registering ? '/login' : '/register'} state={{ from }}>{registering ? 'Log in' : 'Create an account'}</Link></p></section></main>
}
