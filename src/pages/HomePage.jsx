import { useEffect, useState } from 'react'
import { BadgeCheck, HandCoins, MapPin, Search, Star } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import ProviderCard from '../components/ProviderCard.jsx'
import { enabledCategories } from '../data/serviceConfig.js'
import { saveLocation } from '../data/locations.js'
import { getConnectionFee, getProviders } from '../services/api.js'
import { formatMoney } from '../utils/format.js'
import { serviceBlurb, serviceIcon } from '../utils/serviceMeta.js'

// Best-rated artisan from each of three different services, so the section shows variety.
function topPicks(providers) {
  const seen = new Set()
  return providers.filter((provider) => !seen.has(provider.category) && seen.add(provider.category)).slice(0, 3)
}

export default function HomePage() {
  const navigate = useNavigate()
  const [service, setService] = useState('')
  const [area, setArea] = useState('')
  const [providers, setProviders] = useState(null)
  const [error, setError] = useState('')
  const fee = formatMoney(getConnectionFee().amount)
  useEffect(() => { let live = true; getProviders({ sort: 'rating' }).then((items) => { if (live) setProviders(items) }).catch(() => { if (live) setError('Artisans could not load. Try again in a moment.') }); return () => { live = false } }, [])

  function search(event) {
    event.preventDefault()
    const params = new URLSearchParams()
    if (service) params.set('category', service)
    if (area.trim()) { params.set('state', 'Lagos'); params.set('area', area.trim()); saveLocation({ state: 'Lagos', area: area.trim() }) }
    navigate(`/providers${params.size ? `?${params}` : ''}`)
  }

  return <main>
    <section className="hero">
      <div className="hero-inner">
        <div>
          <span className="hero-badge"><MapPin size={14} aria-hidden="true" />Now in Yaba, Surulere and Ikeja</span>
          <h1>Trusted artisans, right near you.</h1>
          <p className="hero-lede">Electricians, plumbers, AC, cleaning and painting. Every artisan ID-checked. Asking is free.</p>
          <form className="search-box" onSubmit={search} role="search" aria-label="Find an artisan">
            <label className="form-field"><span className="field-label">Service</span><select value={service} onChange={(event) => setService(event.target.value)}><option value="">Any service</option>{enabledCategories.map((item) => <option key={item}>{item}</option>)}</select></label>
            <label className="form-field"><span className="field-label">Area</span><input value={area} onChange={(event) => setArea(event.target.value)} placeholder="Yaba, Surulere, Ikeja…" /></label>
            <button className="button button-primary" type="submit"><Search size={18} aria-hidden="true" />Search</button>
          </form>
        </div>
        <div className="phone-mockup" role="img" aria-label="Example: a plumbing request with three artisan replies, one picked">
          <div className="phone-screen" aria-hidden="true">
            <div className="mock-card"><span className="mock-label">Your request</span><strong>Leaking kitchen tap</strong>Surulere · Today</div>
            <span className="mock-label">3 replies</span>
            <div className="mock-card is-picked"><div className="mock-row"><span className="avatar">SA</span><div><strong>Segun A.</strong>Free today · From ₦7,000</div></div></div>
            <div className="mock-card"><div className="mock-row"><span className="avatar">MA</span><div><strong>Musa A.</strong>Free tomorrow · From ₦9,000</div></div></div>
            <div className="mock-card"><div className="mock-row"><span className="avatar">CO</span><div><strong>Chinedu O.</strong>Free Thu · From ₦8,000</div></div></div>
          </div>
        </div>
      </div>
    </section>

    <section className="section" aria-labelledby="services-title">
      <div className="section-inner">
        <h2 id="services-title">What do you need?</h2>
        <div className="service-tiles">
          {enabledCategories.map((category) => { const Icon = serviceIcon(category); return <Link className="service-tile" key={category} to={`/providers?category=${encodeURIComponent(category)}`}><span className="icon-box"><Icon size={22} aria-hidden="true" /></span><strong>{category}</strong><span>{serviceBlurb(category)}</span></Link> })}
        </div>
      </div>
    </section>

    <section className="section section-soft" id="how-it-works" aria-labelledby="how-title">
      <div className="section-inner">
        <h2 id="how-title">How it works</h2>
        <ol className="steps-3">
          <li className="step-card"><span className="step-num">1</span><h3>Post your job</h3><p>Pick a service and tell an artisan what you need. Free.</p></li>
          <li className="step-card"><span className="step-num">2</span><h3>Artisans reply</h3><p>They say if they are free. Your number stays private.</p></li>
          <li className="step-card"><span className="step-num">3</span><h3>Pick and connect, {fee}</h3><p>Get their number and chat. Agree the price directly.</p></li>
        </ol>
        <p className="fee-note">The {fee} connection fee is not the artisan&apos;s price. In this prototype, payment is simulated.</p>
      </div>
    </section>

    <section className="section" aria-labelledby="top-title">
      <div className="section-inner">
        <div className="section-head">
          <div><h2 id="top-title">Top rated near you</h2><p className="muted" style={{ margin: 0 }}>Demo listings for this prototype.</p></div>
          <Link className="text-link" to="/providers">See all</Link>
        </div>
        {error ? <p className="small-error">{error}</p> : providers === null ? <div className="loading-state" role="status">Loading artisans…</div> : <ul className="provider-grid">{topPicks(providers).map((provider) => <ProviderCard key={provider.id} provider={provider} />)}</ul>}
        <div className="trust-strip" style={{ marginTop: 32 }}>
          <div className="trust-item"><span className="icon-box"><BadgeCheck size={22} aria-hidden="true" /></span><div><strong>ID and guarantor checked</strong><span>Before anyone is listed</span></div></div>
          <div className="trust-item"><span className="icon-box"><Star size={22} aria-hidden="true" /></span><div><strong>Real reviews only</strong><span>From finished jobs</span></div></div>
          <div className="trust-item"><span className="icon-box"><HandCoins size={22} aria-hidden="true" /></span><div><strong>Money back if they ghost you</strong><span>On the connection fee</span></div></div>
        </div>
      </div>
    </section>

    <section className="section" style={{ paddingTop: 0 }} aria-labelledby="join-title">
      <div className="section-inner">
        <div className="join-banner">
          <div><h2 id="join-title">Are you an artisan?</h2><p>Get job requests near you. Joining and replying are free.</p></div>
          <Link className="button button-light" to="/join-provider">Join as an artisan</Link>
        </div>
      </div>
    </section>
  </main>
}
