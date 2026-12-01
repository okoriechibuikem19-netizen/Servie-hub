import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import ProviderCard from '../components/ProviderCard.jsx'
import { brand } from '../config/brand.js'
import { enabledCategories } from '../data/serviceConfig.js'
import { getConnectionFee, getProviders } from '../services/api.js'
import { formatMoney } from '../utils/format.js'

const serviceBlurbs = {
  Electrician: 'Tripping breakers, dead sockets, new fittings, changeovers',
  Plumber: 'Leaks, blocked drains, taps, toilets, water pumps',
  'AC technician': 'Servicing, gas refills, units blowing warm air',
  Cleaner: 'Deep cleans, move-ins, after renovation, weekly cleaning',
  Painter: 'Rooms, exteriors, fences, patching and touch-ups',
}

export default function HomePage() {
  const [providers, setProviders] = useState(null)
  const [error, setError] = useState('')
  useEffect(() => { let live = true; getProviders().then((items) => { if (live) setProviders(items) }).catch(() => { if (live) setError('Artisans could not load. Open the artisans page to try again.') }); return () => { live = false } }, [])
  const areas = [...new Set((providers || []).flatMap((provider) => provider.serviceAreas || [provider.area]))].sort()
  const fee = formatMoney(getConnectionFee().amount)

  const steps = [
    ['Send a free request', 'Pick an artisan near you and describe the job. Your phone number and address stay private.'],
    ['The artisan replies', 'They say they are available, or decline. Replying is free for them too.'],
    [`Connect for ${fee}`, 'If you want to continue, pay the Service Hub connection fee to see each other’s phone number and chat privately.'],
    ['Agree the job directly', 'Settle the price, timing and materials with the artisan. The connection fee is not part of their price.'],
    ['Get help if they go quiet', 'If an artisan stops replying after you have connected, ask us to review your fee from the request page.'],
  ]
  const promises = [
    ['Requests are free.', 'You only pay if an artisan is available and you choose to connect.'],
    ['Your number stays private until you connect.', 'Artisans see your area and the job details, not your phone number or address.'],
    ['You agree the price with the artisan.', 'Service Hub does not add anything to their quote.'],
    ['Support if an artisan goes quiet.', 'Ask for a review of your connection fee from the request page.'],
  ]

  return <main>
    <section className="hero band-inner">
      <div className="hero-grid">
        <div>
          <h1>Find a trusted artisan in Lagos</h1>
          <p className="lede">Electricians, plumbers, AC technicians, cleaners and painters near you. Send a free request, see who is available, then connect for {fee} to talk directly.</p>
          <div className="hero-actions">
            <Link className="button button-primary" to="/providers">Find an artisan</Link>
            <a className="text-link" href="#how-it-works">How it works</a>
          </div>
          <p className="hero-note">Requests are free. You only pay the connection fee if you choose to continue.</p>
        </div>
        <nav className="hero-meter" aria-label="Services">
          <h2 style={{ fontSize: 'var(--text-xl)' }}>What do you need?</h2>
          <dl className="checks">
            {enabledCategories.map((category) => <div className="check-item" key={category}><dt><Link to={`/providers?category=${encodeURIComponent(category)}`}>{category}</Link></dt><dd>{serviceBlurbs[category]}</dd></div>)}
          </dl>
        </nav>
      </div>
    </section>

    <section className="band band-zinc" id="how-it-works" aria-labelledby="steps-title">
      <div className="band-inner split">
        <div>
          <h2 id="steps-title">How {brand.name} works</h2>
          <p className="muted">Request first. Connect only when you are both ready.</p>
          <div className="notice" style={{ marginTop: 24 }}><span><strong>About the {fee} connection fee.</strong> It pays for the introduction: both phone numbers and a private chat. It is not the artisan&apos;s price, a deposit or payment for the work. In this prototype, payment is simulated and no money is taken.</span></div>
        </div>
        <ol className="steps">
          {steps.map(([title, text]) => <li key={title}><div><h3>{title}</h3><p>{text}</p></div></li>)}
        </ol>
      </div>
    </section>

    <section className="band" aria-labelledby="trust-title">
      <div className="band-inner split">
        <div>
          <h2 id="trust-title">How we keep it fair</h2>
          <p className="muted">Clear rules for customers and artisans, before anyone pays anything.</p>
        </div>
        <ul className="promise-list">
          {promises.map(([title, text]) => <li key={title}><strong>{title}</strong><span className="muted">{text}</span></li>)}
        </ul>
      </div>
    </section>

    <section className="band band-zinc" aria-labelledby="artisans-title">
      <div className="band-inner">
        <div className="section-head">
          <div><h2 id="artisans-title">Artisans in Lagos</h2><p className="muted" style={{ margin: 0 }}>These are demo listings for this prototype, not real people.</p></div>
          <Link className="text-link" to="/providers">See all artisans</Link>
        </div>
        {error ? <p className="small-error">{error}</p> : providers === null ? <div className="loading-state" role="status">Loading artisans…</div> : <ul className="tech-list">{providers.slice(0, 5).map((provider) => <ProviderCard key={provider.id} provider={provider} />)}</ul>}
        {areas.length > 0 && <div style={{ marginTop: 24 }}><h3>Areas covered</h3><ul className="areas">{areas.map((area) => <li key={area}>{area}</li>)}</ul></div>}
      </div>
    </section>

    <section className="band" aria-labelledby="join-title">
      <div className="band-inner join-callout">
        <div><h2 id="join-title">Are you an artisan in Lagos?</h2><p className="muted" style={{ margin: 0 }}>Receive detailed job requests from customers near you. Joining and replying are free.</p></div>
        <Link className="button button-dark" to="/join-provider">Join as an artisan</Link>
      </div>
    </section>
  </main>
}
