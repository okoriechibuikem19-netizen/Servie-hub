import { useAuth } from '../context/authState.js'
import LocationFields from '../components/LocationFields.jsx'
import { useEffect, useState } from 'react'
import { ArrowLeft, ArrowRight, Check, CircleAlert, LockKeyhole, UserRound } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import ServiceEditor from '../components/ServiceEditor.jsx'
import WorkExamplesEditor from '../components/WorkExamplesEditor.jsx'
import { categories } from '../data/categories.js'
import { createProvider, getWorkImageUrl, publishProvider, releaseWorkImageUrl } from '../services/api.js'
import { createServiceDraft } from '../utils/providerProfile.js'
import { formatMoney } from '../utils/format.js'

const steps = ['Contact details', 'Professional profile', 'Services & pricing', 'Work examples', 'Preview & publish']
const initial = { fullName: '', email: '', phone: '', displayName: '', category: '', categories: [], introduction: '', experienceYears: '', state: 'Lagos', baseArea: '', serviceAreas: [], availability: 'Available this week', services: [createServiceDraft()], work: [] }

export default function JoinProviderPage() {
  const [step, setStep] = useState(0)
  const { user } = useAuth()
  const [profile, setProfile] = useState(() => ({ ...initial, fullName: user.fullName, email: user.email }))
  const [errors, setErrors] = useState({})
  const [serviceErrors, setServiceErrors] = useState({})
  const [busy, setBusy] = useState(false)
  const [submitError, setSubmitError] = useState('')
  const [draftId, setDraftId] = useState('')
  const navigate = useNavigate()

  function setField(field, value) {
    setProfile((current) => {
      if (field === 'category') {
        const categoriesValue = value ? [...new Set([value, ...current.categories])] : current.categories
        return { ...current, category: value, categories: categoriesValue, services: current.services.map((service) => ({ ...service, category: service.category || value })) }
      }
      return { ...current, [field]: value }
    })
    setErrors((current) => ({ ...current, [field]: '' }))
  }

  function toggleCategory(category, checked) {
    setProfile((current) => {
      const selected = checked ? [...new Set([...current.categories, category])] : current.categories.filter((item) => item !== category)
      const nextCategories = selected.length ? selected : current.category ? [current.category] : []
      return { ...current, categories: nextCategories, category: nextCategories.includes(current.category) ? current.category : nextCategories[0] || '', services: current.services.map((service) => nextCategories.includes(service.category) ? service : { ...service, category: nextCategories[0] || '' }) }
    })
    setErrors((current) => ({ ...current, categories: '' }))
  }

  function validateStep(target = step) {
    const next = {}
    if (target === 0) {
      if (!profile.fullName.trim()) next.fullName = 'Enter your full name.'
      if (!/^\S+@\S+\.\S+$/.test(profile.email.trim())) next.email = 'Enter a valid email address.'
      if (!/^\+?[0-9\s()-]{8,18}$/.test(profile.phone.trim())) next.phone = 'Enter a valid phone number.'
    }
    if (target === 1) {
      if (!profile.displayName.trim()) next.displayName = 'Add the name customers should see.'
      if (!profile.category) next.category = 'Choose a main service category.'
      if (!profile.categories.length) next.categories = 'Choose at least one service category.'
      if (!profile.introduction.trim()) next.introduction = 'Add a short introduction.'
      if (profile.experienceYears !== '' && Number(profile.experienceYears) < 0) next.experienceYears = 'Use zero or more years.'
      if (!profile.baseArea) next.baseArea = 'Choose your base neighbourhood.'
      if (!profile.serviceAreas.length) next.serviceAreas = 'Select at least one area you serve.'
      if (!profile.availability) next.availability = 'Choose your availability.'
    }
    setErrors(next)
    return Object.keys(next).length === 0
  }

  function validateServices() {
    const next = {}
    profile.services.forEach((service, index) => {
      if (!service.name.trim()) next[`${index}.name`] = 'Enter a service name.'
      if (!service.description.trim()) next[`${index}.description`] = 'Describe what this service covers.'
      if (!service.category || !profile.categories.includes(service.category)) next[`${index}.category`] = 'Choose one of your provider categories.'
      if (service.pricingType !== 'quote' && (!Number.isFinite(Number(service.price)) || Number(service.price) <= 0)) next[`${index}.price`] = 'Enter a positive NGN amount.'
    })
    setServiceErrors(next)
    return profile.services.length > 0 && Object.keys(next).length === 0
  }

  function nextStep(event) {
    event.preventDefault()
    const valid = step === 2 ? validateServices() : step < 2 ? validateStep() : true
    if (valid) { setErrors({}); setStep((current) => Math.min(4, current + 1)); window.scrollTo({ top: 0, behavior: 'smooth' }) }
  }

  async function publish() {
    if (!validateStep(0)) { setStep(0); return }
    if (!validateStep(1)) { setStep(1); return }
    if (!validateServices()) { setStep(2); return }
    setBusy(true); setSubmitError('')
    try {
      let providerId = draftId
      if (!providerId) {
        const publicProfile = { ...profile }
        delete publicProfile.password
        delete publicProfile.confirmPassword
        const provider = await createProvider({ ...publicProfile, experience: profile.experienceYears ? `${profile.experienceYears} years` : '' })
        providerId = provider.id
        setDraftId(providerId)
      }
      await publishProvider(providerId, true)
      navigate(`/provider?provider=${encodeURIComponent(providerId)}&tab=overview`)
    } catch (error) { setSubmitError(error.message || 'Your profile could not be published.') }
    finally { setBusy(false) }
  }

  return <main className="page-shell fade-in join-page"><header className="page-heading"><span className="eyebrow"><UserRound size={13} /> Provider profile</span><h1>List the services you offer.</h1><p>Help customers find the right provider for everyday needs across Nigeria.</p></header><div className="join-layout"><aside className="join-steps panel" aria-label="Onboarding steps"><p className="step-count">STEP {step + 1} OF {steps.length}</p><div className="step-progress" aria-hidden="true"><span style={{ width: `${((step + 1) / steps.length) * 100}%` }} /></div><nav aria-label="Onboarding progress">{steps.map((label, index) => <button type="button" key={label} className={`step-nav-item ${index === step ? 'current' : ''} ${index < step ? 'done' : ''}`} aria-current={index === step ? 'step' : undefined} onClick={() => { setStep(index); setSubmitError('') }}><span>{index < step ? <Check size={14} /> : index + 1}</span>{label}</button>)}</nav><div className="join-security"><LockKeyhole size={15} /><span>Your listing is linked to your signed-in account.</span></div></aside><section className="join-main panel" aria-labelledby="step-title"><header className="join-main-head"><div><p className="eyebrow">Step {step + 1}</p><h2 id="step-title">{steps[step]}</h2></div><span className="step-count">{step + 1} / {steps.length}</span></header>{submitError && <div className="notice notice-error" role="alert"><CircleAlert size={16} /><span>{submitError}</span></div>}{step === 0 && <AccountStep profile={profile} setField={setField} errors={errors} />}{step === 1 && <ProfileStep profile={profile} setField={setField} toggleCategory={toggleCategory} errors={errors} />}{step === 2 && <ServicesStep services={profile.services} categories={profile.categories} setServices={(services) => setField('services', services)} errors={serviceErrors} />}{step === 3 && <WorkStep work={profile.work} setWork={(work) => setField('work', work)} />}{step === 4 && <PreviewStep profile={profile} onEdit={setStep} />}{step < 4 ? <form className="join-actions" onSubmit={nextStep}><button className="button button-outline" type="button" onClick={() => setStep((current) => Math.max(0, current - 1))} disabled={step === 0}><ArrowLeft size={15} />Back</button><button className="button button-primary" type="submit">Continue <ArrowRight size={15} /></button></form> : <div className="join-actions"><button className="button button-outline" type="button" onClick={() => setStep(3)}><ArrowLeft size={15} />Back</button><button className="button button-primary" type="button" onClick={publish} disabled={busy}>{busy ? 'Publishing profile…' : 'Publish profile'} <Check size={15} /></button></div>}<p className="join-footnote">Providers join and respond to requests for free.</p></section></div></main>
}

function AccountStep({ profile, setField, errors }) {
  return <div className="wizard-fields"><p className="muted">You are creating a profile for {profile.fullName}. Your account email is {profile.email}.</p><Field label="Phone number" name="phone" type="tel" value={profile.phone} error={errors.phone} onChange={(value) => setField('phone', value)} autoComplete="tel" placeholder="08012345678" /><p className="form-help">Your contact details are shared with a customer only after their connection fee is confirmed.</p></div>
}

function ProfileStep({ profile, setField, toggleCategory, errors }) {
  return <div className="wizard-fields"><Field label="Business / display name" name="displayName" value={profile.displayName} onChange={(value) => setField('displayName', value)} /><label className="form-field">Main service category<select value={profile.category} onChange={(event) => setField('category', event.target.value)}><option value="">Choose a category</option>{categories.map((item) => <option key={item}>{item}</option>)}</select></label><fieldset className="area-picker"><legend>Service categories</legend>{categories.map((item) => <label className="check-row" key={item}><input type="checkbox" checked={profile.categories.includes(item)} onChange={(event) => toggleCategory(item, event.target.checked)} />{item}</label>)}</fieldset><label className="form-field">Introduction<textarea value={profile.introduction} onChange={(event) => setField('introduction', event.target.value)} maxLength="600" /></label><Field label="Years in this field (optional)" name="experienceYears" type="number" min="0" value={profile.experienceYears} onChange={(value) => setField('experienceYears', value)} /><LocationFields state={profile.state} area={profile.baseArea} onChange={(value) => { setField('state', value.state); setField('baseArea', value.area); if (value.state !== profile.state) setField('serviceAreas', []) }} />{errors.baseArea && <p className="small-error">{errors.baseArea}</p>}<Field label="Areas served (separated by commas)" name="serviceAreas" value={profile.serviceAreas.join(',')} error={errors.serviceAreas} onChange={(value) => setField('serviceAreas', value.split(','))} /><label className="form-field">Availability<select value={profile.availability} onChange={(event) => setField('availability', event.target.value)}>{['Available today', 'Available this week', 'Weekdays', 'Weekends', 'By appointment'].map((item) => <option key={item}>{item}</option>)}</select></label>{Object.entries(errors).filter(([key]) => !['baseArea', 'serviceAreas'].includes(key)).map(([key, value]) => <p className="small-error" role="alert" key={key}>{value}</p>)}</div>
}
function ServicesStep({ services, categories, setServices, errors }) { return <ServiceEditor services={services} categoryOptions={categories} onChange={setServices} errors={errors} /> }
function WorkStep({ work, setWork }) { return <WorkExamplesEditor work={work} onChange={setWork} /> }
function PreviewStep({ profile, onEdit }) {
  const [imageUrls, setImageUrls] = useState({})
  useEffect(() => {
    let live = true
    const urls = []
    Promise.all(profile.work.map(async (item) => { const url = item.imageId ? await getWorkImageUrl(item.imageId) : null; if (url) urls.push(url); return [item.id, url] })).then((items) => { if (live) setImageUrls(Object.fromEntries(items)); else urls.forEach(releaseWorkImageUrl) })
    return () => { live = false; urls.forEach(releaseWorkImageUrl) }
  }, [profile.work])
  const initialsText = profile.displayName.split(/\s+/).map((part) => part[0]).slice(0, 2).join('').toUpperCase() || 'SP'
  return <div className="provider-preview"><div className="preview-toolbar"><span>Customer profile preview</span><span className="status-pill">Not verified</span></div><section className="preview-profile-head"><span className="avatar teal" aria-hidden="true">{initialsText}</span><div><span className="eyebrow">{profile.categories.join(' · ') || 'Service category'}</span><h3>{profile.displayName || 'Your business name'}</h3><p>{profile.baseArea || 'Base area'} · New on Service Hub</p></div></section><p className="preview-bio">{profile.introduction || 'Your introduction will appear here.'}</p><h3>Services & pricing</h3>{profile.services.map((service) => <div className="service-row" key={service.id}><span><strong>{service.name || 'Service name'}</strong><small>{service.description || 'Description'}</small></span><b>{service.pricingType === 'quote' ? 'Quote required' : `${service.pricingType === 'starting' ? 'From ' : ''}${service.price ? formatMoney(Number(service.price)) : 'Add a price'}`}</b></div>)}<h3 className="preview-work-title">Work examples</h3>{profile.work.length ? <div className="preview-work-grid">{profile.work.map((item, index) => <div className="preview-work-item" key={item.id}>{imageUrls[item.id] ? <img className="preview-work-image" src={imageUrls[item.id]} alt={item.caption || `Work example ${index + 1}`} /> : <div className="preview-work-placeholder">{item.imageId ? 'Loading photo…' : 'No photo attached'}</div>}<span>{item.caption || item.title || `Work example ${index + 1}`}</span></div>)}</div> : <p className="field-help">No work examples added.</p>}<div className="preview-edit-links">{steps.slice(0, 4).map((label, index) => <button type="button" className="filter-clear" key={label} onClick={() => onEdit(index)}>Edit {label.toLowerCase()}</button>)}</div><p className="form-help">New provider listings have no ratings or reviews until genuine feedback is available.</p></div>
}

function Field({ label, name, value, error, onChange, ...props }) { const id = `join-${name}`; return <div className={`form-field ${error ? 'has-error' : ''}`}><label htmlFor={id}>{label}</label><input id={id} value={value} onChange={(event) => onChange(event.target.value)} aria-invalid={Boolean(error)} aria-describedby={error ? `${id}-error` : undefined} {...props} />{error && <span className="field-error" id={`${id}-error`} role="alert">{error}</span>}</div> }
