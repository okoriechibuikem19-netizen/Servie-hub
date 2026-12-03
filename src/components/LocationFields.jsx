import { useId, useState } from 'react'
import { LocateFixed, MapPin } from 'lucide-react'
import { nearestLagosArea, states } from '../data/locations.js'

const messages = {
  denied: 'Location access was not allowed. Type your area instead, or allow location for this site in your browser settings.',
  unavailable: 'Your location could not be found right now. Type your area instead.',
  unsupported: 'This browser cannot share your location. Type your area instead.',
}

// "Use my location": asks the browser (the person sees its permission prompt), then
// fills in the NEAREST LAGOS AREA by name. Only the area name is kept; the exact
// coordinates are never saved or sent anywhere. Outside Lagos, nothing is filled in.
export default function LocationFields({ state, area, onChange, disabled = false }) {
  const [status, setStatus] = useState('idle')
  const [result, setResult] = useState(null)
  const statusId = useId()

  function locate() {
    if (!('geolocation' in navigator) || !window.isSecureContext) { setStatus('unsupported'); return }
    setStatus('locating'); setResult(null)
    navigator.geolocation.getCurrentPosition(
      (position) => {
        const match = nearestLagosArea(position.coords.latitude, position.coords.longitude)
        if (!match) { setStatus('unavailable'); return }
        setResult(match)
        if (match.inLagos) { onChange({ state: 'Lagos', area: match.area }); setStatus('found') }
        else setStatus('outside')
      },
      (error) => setStatus(error.code === error.PERMISSION_DENIED ? 'denied' : 'unavailable'),
      // City-level accuracy is enough to suggest an area, and is quicker and kinder to batteries.
      { enableHighAccuracy: false, timeout: 15000, maximumAge: 5 * 60 * 1000 },
    )
  }

  return <section className="location-fields" aria-label="Service location">
    <div className="location-section-heading"><span className="location-heading-icon"><MapPin size={18} /></span><div><strong>Where is the job?</strong><span>Choose the state, then type your area.</span></div></div>
    <div className="location-input-grid">
      <label className="form-field"><span className="field-label">State / FCT</span><select value={state} disabled={disabled} onChange={(event) => onChange({ state: event.target.value, area: '' })}><option value="">Choose state / FCT</option>{states.map((item) => <option key={item} value={item}>{item === 'FCT' ? 'Abuja / FCT' : item}</option>)}</select></label>
      <label className="form-field"><span className="field-label">Town / neighbourhood</span><input value={area} disabled={disabled || !state} onChange={(event) => onChange({ state, area: event.target.value })} placeholder={!state ? 'Choose a state first' : state === 'FCT' ? 'e.g. Wuse or Gwarinpa' : 'Yaba, Lekki Phase 1, Ikeja GRA…'} /></label>
    </div>
    <div className="location-shortcut-row">
      <button type="button" className="phone-location-trigger" disabled={disabled || status === 'locating'} onClick={locate} aria-describedby={statusId}>
        <LocateFixed size={17} aria-hidden="true" /><span>{status === 'locating' ? 'Finding your area…' : 'Use my location'}</span>
      </button>
      <span className="location-shortcut-help">Or choose your location above</span>
    </div>
    <p id={statusId} className="location-status" role="status" aria-live="polite">
      {status === 'found' && result && <>Nearest area: <strong>{result.area}</strong>{result.distanceKm >= 1 ? ` (about ${result.distanceKm} km)` : ''}. Change it above if that&apos;s not right.</>}
      {status === 'outside' && result && <>You seem to be outside Lagos (about {Math.round(result.distanceKm)} km from {result.area}). Service Hub is in Lagos for now; type your area above.</>}
      {messages[status]}
    </p>
  </section>
}
