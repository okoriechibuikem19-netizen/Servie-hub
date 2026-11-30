import { useEffect, useState } from 'react'
import { Check, Minus } from 'lucide-react'
import { Link } from 'react-router-dom'
import ProviderCard from '../components/ProviderCard.jsx'
import { NightMeter } from '../components/BatteryMeter.jsx'
import { CHECKUP_PRICE } from '../data/serviceConfig.js'
import { getProviders } from '../services/api.js'
import { formatMoney } from '../utils/format.js'

const checks = [
  ['Solar panels', 'Dust and bird droppings, shade from new buildings or trees, cracked cells, loose mounts, and what the panels actually produce in the sun.'],
  ['Batteries', 'Each battery tested under load, not only its resting voltage. Terminals, corrosion, water level on tubular batteries, and how much life is left.'],
  ['Inverter', 'Settings for your battery type, charging current, cooling fan and vents, error history, and how it switches between NEPA, generator and battery.'],
  ['Wiring and safety', 'Cable sizes, fuses and breakers, earthing, surge protection, and any sign of heat or burning.'],
]

const steps = [
  ['Tell us what is happening', 'Choose a technician who covers your area and answer a few questions about your system. It takes about two minutes.'],
  ['A technician accepts', 'Only then are your phone number and address shared. You agree a visit time together.'],
  ['The check-up visit', 'About an hour on site. Show them the inverter, batteries and panels, and they do the rest.'],
  ['You get a written report', 'Every reading, what is fine, what is weak and what is a risk, in plain English.'],
  ['Repairs only if you say yes', 'If something needs fixing, you get a quote first. Nothing is replaced without your go-ahead.'],
]

const reportLines = [
  { item: 'Battery 1 of 4', reading: '12.7V resting, 12.3V under load', verdict: 'ok', label: 'Good' },
  { item: 'Battery 3 of 4', reading: '12.6V resting, 11.2V under load', verdict: 'weak', label: 'Weak', note: 'Holding the other three back. Replace within three months.' },
  { item: 'Inverter charge setting', reading: '30A on 200Ah tubular batteries', verdict: 'fault', label: 'Fix', note: 'Too high and shortens battery life. Reset to 20A during the visit.' },
  { item: 'Panels', reading: '6 of 6 producing, 2 shaded after 3pm', verdict: 'weak', label: 'Weak', note: 'New building next door. Moving two panels would recover about an hour of charging.' },
  { item: 'Earthing', reading: 'Connected and tested', verdict: 'ok', label: 'Good' },
]

const promises = [
  ['The price is fixed before anyone comes.', 'You pay the same whether we find one problem or ten.'],
  ['Nothing is repaired without your yes.', 'Repairs are quoted separately, and you can say no.'],
  ['Your number stays private until a technician accepts.', 'Technicians see your area and your answers, not your contact details.'],
  ['You keep the report.', 'Use it to decide, compare quotes or plan an upgrade later.'],
]

export default function HomePage() {
  const [providers, setProviders] = useState(null)
  const [error, setError] = useState('')
  useEffect(() => { let live = true; getProviders().then((items) => { if (live) setProviders(items) }).catch(() => { if (live) setError('Technicians could not load. Open the technicians page to try again.') }); return () => { live = false } }, [])
  const areas = [...new Set((providers || []).flatMap((provider) => provider.serviceAreas || [provider.area]))].sort()
  const price = formatMoney(CHECKUP_PRICE)

  return <main>
    <section className="hero band-inner">
      <div className="hero-grid">
        <div>
          <h1>Is your inverter going off at night?</h1>
          <p className="lede">Batteries that used to last till morning now die before 3am. When light comes, they still don&apos;t charge full. One visit from a solar technician tells you why.</p>
          <p className="hero-price"><span className="reading">{price}</span><span className="muted">fixed, for panels, batteries, inverter and wiring.</span></p>
          <div className="hero-actions">
            <Link className="button button-primary" to="/providers">Book a check-up</Link>
            <a className="text-link" href="#what-we-check">See what we check</a>
          </div>
          <p className="hero-note">Requests are free. Your contact details are shared only once a technician accepts.</p>
        </div>
        <figure className="hero-meter" style={{ margin: 0 }}>
          <NightMeter />
          <figcaption>The night we hear about most: batteries that should last till morning, flat before 3am.</figcaption>
        </figure>
      </div>
    </section>

    <section className="band" id="what-we-check" aria-labelledby="checks-title">
      <div className="band-inner split">
        <div>
          <h2 id="checks-title">What the check-up covers</h2>
          <p className="muted">Four parts of your system, checked on site with a meter, not guessed from the outside.</p>
        </div>
        <dl className="checks">
          {checks.map(([name, detail]) => <div className="check-item" key={name}><dt>{name}</dt><dd>{detail}</dd></div>)}
        </dl>
      </div>
    </section>

    <section className="band band-zinc" id="how-it-works" aria-labelledby="steps-title">
      <div className="band-inner split">
        <div>
          <h2 id="steps-title">How the check-up works</h2>
          <p className="muted">From your request to a clear answer, usually within the week.</p>
        </div>
        <ol className="steps">
          {steps.map(([title, text]) => <li key={title}><div><h3>{title}</h3><p>{text}</p></div></li>)}
        </ol>
      </div>
    </section>

    <section className="band" aria-labelledby="price-title">
      <div className="band-inner price-block">
        <div>
          <h2 id="price-title">One fixed price</h2>
          <p className="price-figure">{price}</p>
          <p className="muted">For the check-up, anywhere we cover in Lagos. Illustrative price for this prototype.</p>
          <Link className="button button-primary" to="/providers">Book a check-up</Link>
        </div>
        <div className="price-lists">
          <div className="included"><h3>Included</h3><ul>
            <li><Check size={18} aria-hidden="true" />One visit to your home or shop</li>
            <li><Check size={18} aria-hidden="true" />All four checks: panels, batteries, inverter, wiring</li>
            <li><Check size={18} aria-hidden="true" />Small fixes like settings and loose terminals, on the spot</li>
            <li><Check size={18} aria-hidden="true" />A written report you keep</li>
          </ul></div>
          <div className="excluded"><h3>Not included</h3><ul>
            <li><Minus size={18} aria-hidden="true" />Replacement batteries, panels or parts</li>
            <li><Minus size={18} aria-hidden="true" />Repair work, which is quoted separately</li>
            <li><Minus size={18} aria-hidden="true" />New installations or system upgrades</li>
          </ul></div>
        </div>
      </div>
    </section>

    <section className="band band-zinc" aria-labelledby="trust-title">
      <div className="band-inner split">
        <div>
          <h2 id="trust-title">What you get at the end</h2>
          <p className="muted">A report like this one, written for you, not for another technician.</p>
          <article className="report-sample" aria-label="Example check-up report">
            <div className="report-head"><strong>Check-up report</strong><span>Example only, not a real customer</span></div>
            <ul className="report-lines">
              {reportLines.map((line) => <li key={line.item}>
                <span><strong>{line.item}</strong><br /><span className="reading" style={{ fontWeight: 500 }}>{line.reading}</span></span>
                <span className={`verdict ${line.verdict}`}>{line.label}</span>
                {line.note && <span className="note">{line.note}</span>}
              </li>)}
            </ul>
          </article>
        </div>
        <div>
          <h2>How we keep it straight</h2>
          <ul className="promise-list">
            {promises.map(([title, text]) => <li key={title}><strong>{title}</strong><span className="muted">{text}</span></li>)}
          </ul>
        </div>
      </div>
    </section>

    <section className="band" aria-labelledby="tech-title">
      <div className="band-inner">
        <div className="section-head">
          <div><h2 id="tech-title">Technicians in Lagos</h2><p className="muted" style={{ margin: 0 }}>These are demo listings for this prototype, not real people.</p></div>
          <Link className="text-link" to="/providers">See all technicians</Link>
        </div>
        {error ? <p className="small-error">{error}</p> : providers === null ? <div className="loading-state" role="status">Loading technicians…</div> : <ul className="tech-list">{providers.slice(0, 4).map((provider) => <ProviderCard key={provider.id} provider={provider} />)}</ul>}
        {areas.length > 0 && <div style={{ marginTop: 24 }}><h3>Areas covered</h3><ul className="areas">{areas.map((area) => <li key={area}>{area}</li>)}</ul></div>}
      </div>
    </section>

    <section className="band band-zinc" aria-labelledby="join-title">
      <div className="band-inner join-callout">
        <div><h2 id="join-title">Are you a solar technician in Lagos?</h2><p className="muted" style={{ margin: 0 }}>Get detailed check-up requests from customers near you. Joining is free.</p></div>
        <Link className="button button-dark" to="/join-provider">Join as a technician</Link>
      </div>
    </section>
  </main>
}
