import LocationFields from '../components/LocationFields.jsx'
import ProviderRequests from '../components/ProviderRequests.jsx'
import { useEffect, useState } from 'react'
import { CheckCircle2, Eye } from 'lucide-react'
import { Link, Navigate, useSearchParams } from 'react-router-dom'
import ServiceEditor from '../components/ServiceEditor.jsx'
import WorkExamplesEditor from '../components/WorkExamplesEditor.jsx'
import { categories, serviceGroups } from '../data/categories.js'
import { getOwnedProvider, publishProvider, updateProvider } from '../services/api.js'

const tabs = [['overview', 'Overview'], ['requests', 'Requests'], ['profile', 'Edit profile'], ['services', 'Services & prices'], ['work', 'Work examples'], ['availability', 'Availability']]

export default function ProviderWorkspaceManager() {
  const [searchParams] = useSearchParams()
  const [providers, setProviders] = useState([])
  const [selectedId, setSelectedId] = useState('')
  const [activeTab, setActiveTab] = useState(() => searchParams.get('tab') || 'overview')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [busyId, setBusyId] = useState('')
  const [notice, setNotice] = useState('')
  useEffect(() => {
    let live = true
    getOwnedProvider().then((profile) => {
      const items = profile ? [profile] : []
      if (!live) return
      setProviders(items)
      setSelectedId(profile?.id || '')
    }).catch(() => { if (live) setError('Your profile could not be loaded. Refresh the page to try again.') }).finally(() => { if (live) setLoading(false) })

    return () => { live = false }
  }, [])
  const selected = providers.find((provider) => provider.id === selectedId)
  async function saveProfile(changes, successMessage = 'Profile changes saved.') {
    if (!selected) return
    setBusyId('profile'); setError(''); setNotice('')
    try {
      const updated = await updateProvider(selected.id, changes)
      setProviders((current) => current.map((provider) => provider.id === updated.id ? updated : provider))
      setNotice(successMessage)
    } catch (problem) { setError(problem.message || 'Changes could not be saved.') }
    finally { setBusyId(''); setLoading(false) }
  }
  async function togglePublished() {
    if (!selected) return
    const next = selected.published === false
    if (!next && !window.confirm('Unpublish this profile? Existing booking records will remain available.')) return
    setBusyId('profile'); setError(''); setNotice('')
    try {
      const updated = await publishProvider(selected.id, next)
      setProviders((current) => current.map((provider) => provider.id === updated.id ? updated : provider))
      setNotice(next ? 'Your profile is published. Customers can find you.' : 'Profile unpublished. Existing booking records were preserved.')
    } catch (problem) { setError(problem.message || 'Profile visibility could not be updated.') }
    finally { setBusyId('') }
  }
  if (loading) return <main className="page-shell"><div className="loading-state" role="status">Loading your workspace…</div></main>
  if (!selected && !error) return <Navigate to="/join-provider" replace />
  if (!selected) return <main className="page-shell"><div className="empty-state"><h1>You have no technician profile yet</h1><p>Create a profile to start receiving check-up requests.</p><Link to="/join-provider" className="button button-primary">Join as a technician</Link></div></main>
  const previewUrl = `/providers/${selected.id}?preview=1`
  return <main className="page-shell"><header className="workspace-top"><div className="page-heading" style={{ margin: 0 }}><h1>Technician workspace</h1><p>Manage your public listing and customer requests.</p></div></header><div className="workspace-provider-bar"><div><span className="workspace-current-name">{selected.name}</span><span className={`status-pill ${selected.published === false ? 'pending' : 'accepted'}`}>{selected.published === false ? 'Unpublished' : 'Published'}</span></div><div className="workspace-provider-actions"><Link className="button button-outline button-small" to={previewUrl}><Eye size={14} />Preview profile</Link><button className={`button button-small ${selected.published === false ? 'button-primary' : 'button-outline'}`} type="button" onClick={togglePublished} disabled={busyId === 'profile'}>{busyId === 'profile' ? 'Saving…' : selected.published === false ? 'Publish profile' : 'Unpublish profile'}</button></div></div><div className="workspace-tabs" role="tablist" aria-label="Workspace sections">{tabs.map(([value, title]) => <button type="button" role="tab" aria-selected={activeTab === value} key={value} onClick={() => setActiveTab(value)}>{title}</button>)}</div>{notice && <div className="notice" role="status" style={{ marginBottom: 15 }}><CheckCircle2 size={16} /><span>{notice}</span></div>}{error && <p className="small-error" role="alert">{error} </p>}{['overview', 'requests'].includes(activeTab) && <ProviderRequests key={selected.id} providerId={selected.id} />}{activeTab === 'profile' && <ProfileManager key={`${selected.id}-${selected.updatedAt || ''}`} provider={selected} busy={busyId === 'profile'} onSave={(value) => saveProfile(value)} />}{activeTab === 'services' && <ServicesManager key={`${selected.id}-${selected.updatedAt || ''}`} provider={selected} busy={busyId === 'profile'} onSave={(services) => saveProfile({ services }, 'Services and prices saved.')} />}{activeTab === 'work' && <WorkManager key={`${selected.id}-${selected.updatedAt || ''}`} provider={selected} busy={busyId === 'profile'} onSave={(work) => saveProfile({ work }, 'Work examples saved.')} />}{activeTab === 'availability' && <AvailabilityManager key={`${selected.id}-${selected.updatedAt || ''}`} provider={selected} busy={busyId === 'profile'} onSave={(availability) => saveProfile({ availability, availableNow: ['Available today', 'Available this week'].includes(availability) }, 'Availability updated.')} />}<p className="form-help workspace-transition-help">Request status changes appear in customer bookings. Availability is not job acceptance. Contact details are shared after the customer pays the connection fee.</p></main>
}

function ProfileManager({ provider, busy, onSave }) {
  const [draft, setDraft] = useState(() => ({ name: provider.name, category: provider.category, categories: provider.categories || [provider.category], bio: provider.bio || '', experienceYears: provider.experienceYears ?? (Number.parseInt(provider.experience, 10) || ''), state: provider.state || 'Lagos', baseArea: provider.baseArea || provider.area, serviceAreas: provider.serviceAreas || [provider.area] }))
  const [error, setError] = useState('')
  function change(key, value) { setDraft((current) => ({ ...current, [key]: value })) }
  function toggleCategory(category, checked) { const selected = checked ? [...new Set([...draft.categories, category])] : draft.categories.filter((item) => item !== category); const next = selected.length ? selected : [draft.category]; change('categories', next); if (!next.includes(draft.category)) change('category', next[0]) }
  function submit(event) {
    event.preventDefault()
    if (!draft.name.trim() || !draft.bio.trim() || !draft.category || !draft.categories.length || !draft.baseArea || !draft.serviceAreas.length) { setError('Complete the required profile fields and choose categories and service areas.'); return }
    setError('')
    onSave({ displayName: draft.name, category: draft.category, categories: draft.categories, bio: draft.bio, introduction: draft.bio, experienceYears: Number(draft.experienceYears) || 0, experience: draft.experienceYears ? `${draft.experienceYears} years` : '', state: draft.state, baseArea: draft.baseArea, area: draft.baseArea, serviceAreas: draft.serviceAreas })
  }
  return <form className="management-panel panel" onSubmit={submit}><div className="management-panel-head"><div><h2>Edit profile</h2><p>Update what customers see about your services and location.</p></div></div>{error && <p className="small-error" role="alert">{error}</p>}<div className="management-form-grid"><Field label="Business / display name" value={draft.name} onChange={(value) => change('name', value)} /><label className="form-field"><span className="field-label">Main service category</span><select value={draft.category} onChange={(event) => change('category', event.target.value)}>{categories.map((category) => <option key={category}>{category}</option>)}</select></label><fieldset className="area-picker management-span"><legend>Service categories</legend>{serviceGroups.map((group) => <div className="category-choice-group" key={group.id}><strong>{group.label}</strong><div className="area-check-grid">{group.categories.map((category) => <label className="check-row" key={category}><input type="checkbox" checked={draft.categories.includes(category)} onChange={(event) => toggleCategory(category, event.target.checked)} />{category}</label>)}</div></div>)}</fieldset><label className="form-field management-span"><span className="field-label">Introduction</span><textarea value={draft.bio} onChange={(event) => change('bio', event.target.value)} maxLength="600" /></label><Field label="Years in this field (optional)" type="number" min="0" value={draft.experienceYears} onChange={(value) => change('experienceYears', value)} /><div className="management-span"><LocationFields state={draft.state} area={draft.baseArea} onChange={(value) => { change('state', value.state); change('baseArea', value.area); if (value.state !== draft.state) change('serviceAreas', []) }} /></div><fieldset className="area-picker management-span"><legend>Areas served</legend><input aria-label="Areas served" value={draft.serviceAreas.join(',')} onChange={(event) => change('serviceAreas', event.target.value.split(','))} placeholder="Areas in your state, separated by commas" /></fieldset></div><button className="button button-primary" type="submit" disabled={busy}>{busy ? 'Saving…' : 'Save profile'}</button></form>
}

function ServicesManager({ provider, busy, onSave }) {
  const [services, setServices] = useState(() => provider.services)
  const [errors, setErrors] = useState({})
  function submit(event) { event.preventDefault(); const next = {}; services.forEach((service, index) => { if (!service.name.trim()) next[`${index}.name`] = 'Enter a service name.'; if (!service.description.trim()) next[`${index}.description`] = 'Describe what this service covers.'; if (!(provider.categories || [provider.category]).includes(service.category)) next[`${index}.category`] = 'Choose one of your listed categories.'; if (service.pricingType !== 'quote' && (!Number.isFinite(Number(service.price)) || Number(service.price) <= 0)) next[`${index}.price`] = 'Enter a positive NGN amount.' }); setErrors(next); if (!services.length || Object.keys(next).length) return; onSave(services.map((service) => ({ ...service, price: service.pricingType === 'quote' ? null : Number(service.price) }))) }
  return <form className="management-panel panel" onSubmit={submit}><div className="management-panel-head"><div><h2>Services & prices</h2><p>Set a category, service scope and price type for each listing.</p></div></div><ServiceEditor services={services} onChange={setServices} errors={errors} categoryOptions={provider.categories || [provider.category]} /><button className="button button-primary" type="submit" disabled={busy}>{busy ? 'Saving…' : 'Save services'}</button></form>
}

function WorkManager({ provider, busy, onSave }) {
  const [work, setWork] = useState(() => provider.work || [])
  return <section className="management-panel panel"><div className="management-panel-head"><div><h2>Work examples</h2><p>Photos are optional, stored on this device, and are not uploaded to a server.</p></div></div><WorkExamplesEditor work={work} onChange={setWork} /><button className="button button-primary" type="button" disabled={busy} onClick={() => onSave(work)}>{busy ? 'Saving…' : 'Save work examples'}</button></section>
}

function AvailabilityManager({ provider, busy, onSave }) {
  const [availability, setAvailability] = useState(provider.availability || 'By appointment')
  return <section className="management-panel panel"><div className="management-panel-head"><div><h2>Availability</h2><p>This summary appears on your public profile and in search.</p></div></div><label className="form-field availability-field"><span className="field-label">Current availability</span><select value={availability} onChange={(event) => setAvailability(event.target.value)}><option>Available today</option><option>Available this week</option><option>Weekdays</option><option>Weekends</option><option>By appointment</option><option>Next available: Wednesday</option><option>Next available: Thursday</option><option>Next available: Friday</option></select></label><button className="button button-primary" type="button" disabled={busy} onClick={() => onSave(availability)}>{busy ? 'Saving…' : 'Update availability'}</button></section>
}

function Field({ label, value, onChange, ...props }) { const id = `manage-${label.toLowerCase().replace(/[^a-z0-9]+/g, '-')}`; return <div className="form-field"><label htmlFor={id}>{label}</label><input id={id} value={value} onChange={(event) => onChange(event.target.value)} {...props} /></div> }
