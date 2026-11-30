import { useAuth } from '../context/authState.js'
import { useEffect, useState } from 'react'
import { Menu, RotateCcw, UserRound, X } from 'lucide-react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { resetDemoData } from '../services/api.js'
import { brand } from '../config/brand.js'

const YEAR = new Date().getFullYear()

// The logo: a small battery with two of three cells charged.
export function BrandMark() {
  return <span className="brand-mark" aria-hidden="true"><i /><i /><i /></span>
}

export default function SiteLayout() {
  const location = useLocation()
  const { user, logout } = useAuth()
  const [accountOpen, setAccountOpen] = useState(false)
  const [menuOpen, setMenuOpen] = useState(false)
  const [resetting, setResetting] = useState(false)
  function signOut() { logout(); window.location.replace('/') }
  useEffect(() => { const frame = requestAnimationFrame(() => { if (location.hash) document.getElementById(location.hash.slice(1))?.scrollIntoView({ behavior: 'smooth' }); else window.scrollTo(0, 0) }); return () => cancelAnimationFrame(frame) }, [location.pathname, location.hash])
  async function reset() {
    if (!window.confirm('Remove locally created technician profiles and saved work photos? Messages will be cleared. Existing requests will remain.')) return
    setResetting(true)
    await resetDemoData()
    window.location.reload()
  }
  const closeAccount = (event) => { if (event.key === 'Escape') setAccountOpen(false) }
  return <>
    <a className="skip-link" href="#content">Skip to content</a>
    <header className="site-header">
      <div className="header-inner">
        <Link className="brand" to="/" aria-label={`${brand.name} home`}><BrandMark /><span className="brand-name">{brand.name}</span></Link>
        <nav className={`main-nav ${menuOpen ? 'open' : ''}`} id="main-nav" aria-label="Main navigation" onClick={(event) => { if (event.target.closest('a')) { setMenuOpen(false); setAccountOpen(false) } }}>
          <NavLink to="/providers">Technicians</NavLink>
          <NavLink to="/bookings">My requests</NavLink>
          <NavLink to="/join-provider">For technicians</NavLink>
          {user ? <div className="account-control">
            <button type="button" className="account-toggle" aria-expanded={accountOpen} aria-controls="account-links" onClick={() => setAccountOpen((open) => !open)} onKeyDown={closeAccount}><UserRound size={18} aria-hidden="true" />Hi, {user.fullName.split(/\s+/)[0]}</button>
            {accountOpen && <div className="account-dropdown" id="account-links" onKeyDown={closeAccount}>
              <Link to="/bookings">My requests</Link>
              <Link to="/provider">{user.intent === 'provider' ? 'Technician workspace' : 'Offer your services'}</Link>
              <Link to="/demo-provider">Demo technician workspace</Link>
              <button type="button" onClick={signOut}>Log out</button>
            </div>}
          </div> : <NavLink to="/login">Log in</NavLink>}
        </nav>
        <Link className="button button-primary button-small header-cta" to="/providers">Book a check-up</Link>
        <button className="mobile-menu" type="button" onClick={() => setMenuOpen((open) => !open)} aria-label={menuOpen ? 'Close menu' : 'Open menu'} aria-expanded={menuOpen} aria-controls="main-nav">{menuOpen ? <X size={20} /> : <Menu size={20} />}</button>
      </div>
    </header>
    <div id="content" tabIndex={-1}><Outlet key={user?.id || 'visitor'} /></div>
    <footer className="site-footer">
      <div className="footer-main">
        <div>
          <Link className="brand" to="/"><BrandMark /><span className="brand-name">{brand.name}</span></Link>
          <p style={{ marginTop: 12 }}>{brand.tagline}. A fixed-price check of your panels, batteries, inverter and wiring, and a straight answer about what is wrong.</p>
        </div>
        <nav className="footer-links" aria-label="Footer">
          <span className="footer-heading">Customers</span>
          <Link to="/providers">Book a check-up</Link>
          <Link to="/#how-it-works">How the check-up works</Link>
          <Link to="/bookings">My requests</Link>
          <Link to="/contact">Contact us</Link>
        </nav>
        <nav className="footer-links" aria-label="For technicians">
          <span className="footer-heading">Technicians</span>
          <Link to="/join-provider">Join as a technician</Link>
          <Link to="/provider">Technician workspace</Link>
        </nav>
      </div>
      <div className="footer-bottom">
        <span>Prototype with demo listings. No payments are taken.</span>
        <button className="footer-reset" type="button" disabled={resetting} onClick={reset}><RotateCcw size={14} aria-hidden="true" />{resetting ? 'Resetting…' : 'Reset demo'}</button>
        <span>© {YEAR} {brand.name}</span>
      </div>
    </footer>
  </>
}
