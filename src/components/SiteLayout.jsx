import { useAuth } from '../context/authState.js'
import { useEffect, useState } from 'react'
import { Menu, RotateCcw, UserRound, Wrench, X } from 'lucide-react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { getConnectionFee, resetDemoData } from '../services/api.js'
import { USE_MOCK } from '../services/auth.js'
import { resendVerification } from '../services/accountApi.js'
import { brand } from '../config/brand.js'
import ServerWakeBanner from './ServerWakeBanner.jsx'

const YEAR = new Date().getFullYear()

// The logo: a green rounded square with a white wrench.
export function BrandMark() {
  return <span className="brand-mark" aria-hidden="true"><Wrench size={20} strokeWidth={2.25} /></span>
}

export default function SiteLayout() {
  const location = useLocation()
  const { user, logout } = useAuth()
  const [accountOpen, setAccountOpen] = useState(false)
  const [menuOpen, setMenuOpen] = useState(false)
  const [resetting, setResetting] = useState(false)
  const [logoutError, setLogoutError] = useState('')
  const [loggingOut, setLoggingOut] = useState(false)
  // Waits for the server to end the session. If that fails, the user stays
  // logged in and sees why, rather than a false "logged out".
  async function signOut() {
    setLoggingOut(true); setLogoutError('')
    try { await logout(); window.location.replace('/') }
    catch (problem) { setLogoutError(problem.message || 'Logout failed. Try again.') }
    finally { setLoggingOut(false) }
  }
  useEffect(() => { const frame = requestAnimationFrame(() => { if (location.hash) document.getElementById(location.hash.slice(1))?.scrollIntoView({ behavior: 'smooth' }); else window.scrollTo(0, 0) }); return () => cancelAnimationFrame(frame) }, [location.pathname, location.hash])
  async function reset() {
    if (!window.confirm('Remove locally created artisan profiles and saved work photos? Simulated connections and messages will be cleared. Existing requests will remain.')) return
    setResetting(true)
    await resetDemoData()
    window.location.reload()
  }
  const closeAccount = (event) => { if (event.key === 'Escape') setAccountOpen(false) }
  const closeMenus = (event) => { if (event.target.closest('a')) { setMenuOpen(false); setAccountOpen(false) } }
  return <>
    <a className="skip-link" href="#content">Skip to content</a>
    <header className="site-header">
      <div className="header-inner">
        <Link className="brand" to="/" aria-label={`${brand.name} home`}><BrandMark /><span className="brand-name">{brand.name}</span></Link>
        <nav className={`main-nav ${menuOpen ? 'open' : ''}`} id="main-nav" aria-label="Main navigation" onClick={closeMenus}>
          <NavLink to="/providers">Find artisans</NavLink>
          <Link to="/#how-it-works">How it works</Link>
          <NavLink to="/join-provider">For artisans</NavLink>
          {user ? <div className="account-control">
            <button type="button" className="account-toggle" aria-expanded={accountOpen} aria-controls="account-links" onClick={() => setAccountOpen((open) => !open)} onKeyDown={closeAccount}><UserRound size={18} aria-hidden="true" />Hi, {user.fullName.split(/\s+/)[0]}</button>
            {accountOpen && <div className="account-dropdown" id="account-links" onKeyDown={closeAccount}>
              <Link to="/bookings">My requests</Link>
              <Link to="/provider">{user.intent === 'provider' ? 'Artisan workspace' : 'Offer your services'}</Link>
              {user.isAdmin && <Link to="/admin">Admin</Link>}
              {USE_MOCK && <Link to="/demo-provider">Demo artisan workspace</Link>}
              <button type="button" onClick={signOut} disabled={loggingOut}>{loggingOut ? 'Logging out…' : 'Log out'}</button>
              {logoutError && <p role="alert" className="small-error" style={{ padding: '0 12px' }}>{logoutError}</p>}
            </div>}
          </div> : <NavLink to="/login">Log in</NavLink>}
        </nav>
        {/* No "one job to many artisans" flow exists yet, so posting a job starts by choosing an artisan. */}
        <Link className="button button-primary button-small header-cta" to="/providers">Post a job</Link>
        <button className="mobile-menu" type="button" onClick={() => setMenuOpen((open) => !open)} aria-label={menuOpen ? 'Close menu' : 'Open menu'} aria-expanded={menuOpen} aria-controls="main-nav">{menuOpen ? <X size={20} /> : <Menu size={20} />}</button>
      </div>
    </header>
    {!USE_MOCK && <ServerWakeBanner />}
    {!USE_MOCK && user && !user.emailVerified && <VerifyEmailBanner email={user.email} />}
    <div id="content" tabIndex={-1}><Outlet key={user?.id || 'visitor'} /></div>
    <footer className="site-footer">
      <div className="footer-inner">
        <Link className="brand" to="/"><BrandMark /><span className="brand-name">{brand.name}</span></Link>
        <nav className="footer-links" aria-label="Footer">
          <Link to="/providers">Find artisans</Link>
          <Link to="/#how-it-works">How it works</Link>
          <Link to="/join-provider">For artisans</Link>
          <Link to="/bookings">My requests</Link>
          <Link to="/contact">Contact us</Link>
          <Link to="/terms">Terms (draft)</Link>
          <Link to="/privacy">Privacy (draft)</Link>
        </nav>
        <div className="footer-bottom">
          <span>© {YEAR} {brand.name}, Lagos</span>
          {USE_MOCK ? <>
            <span>Prototype: demo listings, payments simulated.</span>
            <button className="footer-reset" type="button" disabled={resetting} onClick={reset}><RotateCcw size={14} aria-hidden="true" />{resetting ? 'Resetting…' : 'Reset demo'}</button>
          </> : getConnectionFee().demoMode && <span>Demo mode: payments are simulated, no real money is taken.</span>}
        </div>
      </div>
    </footer>
  </>
}

// Shown until the account's email is confirmed (the server needs it before requests and artisan profiles).
function VerifyEmailBanner({ email }) {
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  async function resend() {
    setBusy(true)
    try { setNote((await resendVerification()).message) } catch (problem) { setNote(problem.message) } finally { setBusy(false) }
  }
  return <div className="verify-banner" role="status"><span>Please confirm your email: we sent a link to <strong>{email}</strong>.</span>
    {note ? <span>{note}</span> : <button type="button" className="button button-outline button-small" disabled={busy} onClick={resend}>{busy ? 'Sending…' : 'Send a new link'}</button>}</div>
}
