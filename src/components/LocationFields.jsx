import { useId, useState } from 'react'
import { ArrowRight, LocateFixed, MapPin, Smartphone, X } from 'lucide-react'
import { states } from '../data/locations.js'

export default function LocationFields({ state, area, onChange, disabled = false, onDemoSearch }) {
  const [showPrompt, setShowPrompt] = useState(false)
  const promptId = useId()
  return <section className="location-fields" aria-label="Service location">
    <div className="location-section-heading"><span className="location-heading-icon"><MapPin size={18} /></span><div><strong>Where do you need a service?</strong><span>Choose your location anywhere in Nigeria.</span></div></div>
    <div className="location-input-grid">
      <label className="form-field"><span className="field-label">State / FCT</span><select value={state} disabled={disabled} onChange={(event) => onChange({ state: event.target.value, area: '' })}><option value="">Choose state / FCT</option>{states.map((item) => <option key={item} value={item}>{item === 'FCT' ? 'Abuja / FCT' : item}</option>)}</select></label>
      <label className="form-field"><span className="field-label">Town / neighbourhood</span><input value={area} disabled={disabled || !state} onChange={(event) => onChange({ state, area: event.target.value })} placeholder={!state ? 'Choose a state first' : state === 'FCT' ? 'e.g. Wuse or Gwarinpa' : 'Enter your town or area'} /></label>
    </div>
    {<div className="phone-location-demo">
      <div className="location-shortcut-row"><button type="button" className="phone-location-trigger" disabled={disabled} onClick={() => setShowPrompt((value) => !value)} aria-expanded={showPrompt} aria-controls={promptId}><LocateFixed size={17} /><span>Use my location</span><span className="location-demo-badge">Demo</span></button><span className="location-shortcut-help">Or choose your location above</span></div>
      {showPrompt && <div id={promptId} className="phone-location-prompt"><div className="location-prompt-heading"><span className="location-heading-icon"><Smartphone size={19} /></span><strong>Enable location on your phone</strong><button type="button" className="location-prompt-close" aria-label="Close phone location instructions" onClick={() => setShowPrompt(false)}><X size={17} /></button></div><p>Turn on Location in your phone settings. In the live app, you would then allow access to find services near you.</p><div className="location-sample-note"><MapPin size={15} /><span><strong>Demo location: Yaba, Lagos</strong><br />This preview does not access your phone's GPS.</span></div><div className="phone-location-actions"><button type="button" className="button button-primary" onClick={() => { setShowPrompt(false); (onDemoSearch || onChange)({ state: 'Lagos', area: 'Yaba' }) }}>{onDemoSearch ? 'Try demo search' : 'Use demo location'} <ArrowRight size={15} /></button><button type="button" className="location-manual-action" onClick={() => setShowPrompt(false)}>Choose location manually</button></div></div>}
    </div>}
  </section>
}
