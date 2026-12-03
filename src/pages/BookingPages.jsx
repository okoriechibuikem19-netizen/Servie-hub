import { useAuth } from '../context/authState.js'
import { USE_MOCK } from '../services/auth.js'
import RequestConnection from '../components/RequestConnection.jsx'
import LocationFields from '../components/LocationFields.jsx'
import { readLocation } from '../data/locations.js'
import { useEffect, useMemo, useRef, useState } from 'react'
import { CalendarDays, ChevronLeft, Clock3, MapPin, TriangleAlert } from 'lucide-react'
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom'
import { createBooking, getBooking, getBookings, getConnectionFee, getProvider, updateBookingStatus } from '../services/api.js'
import { getRequestFields } from '../data/categories.js'
import { formatDate, formatMoney, formatServicePrice, statusLabel } from '../utils/format.js'
import RequestProgress from '../components/RequestProgress.jsx'
import { stageFor } from '../utils/requestStages.js'

const times = ['08:00', '09:00', '10:00', '11:00', '12:00', '13:00', '14:00', '15:00', '16:00']
const today = new Date()
const minDate = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`

export function BookingFormPage() {
  const { user } = useAuth()
  const { providerId } = useParams()
  const navigate = useNavigate()
  const location = useLocation()
  const [provider, setProvider] = useState(undefined)
  const [values, setValues] = useState({ service: '', time: '', customerName: user.fullName, email: user.email, phone: '', budget: '', state: readLocation().state, area: readLocation().area, address: '' })
  const [answers, setAnswers] = useState({})
  const [errors, setErrors] = useState({})
  const [submitting, setSubmitting] = useState(false)
  const [submitError, setSubmitError] = useState('')
  const submitLock = useRef(false)
  useEffect(() => { getProvider(providerId).then((item) => { setProvider(item); if (item?.services[0]) setValues((old) => ({ ...old, service: item.services[0].id })) }) }, [providerId])
  const service = provider?.services.find((item) => item.id === values.service || item.name === values.service)
  const category = service?.category || provider?.category || ''
  const fields = getRequestFields(category)
  const onlineLesson = ['Maths tutor', 'English tutor', 'Coding tutor'].includes(category) && answers.lessonFormat === 'Online'
  function changeValue(event) {
    const { name, value } = event.target
    setValues((current) => ({ ...current, [name]: value, ...(name === 'service' ? { area: '', address: '' } : {}) }))
    if (name === 'service') { setAnswers({}); setErrors({}) }
    else setErrors((current) => ({ ...current, [name]: '' }))
  }
  function changeAnswer(key, value) {
    setAnswers((current) => ({ ...current, [key]: value }))
    setErrors((current) => ({ ...current, [`answer.${key}`]: '' }))
    if (key === 'lessonFormat' && value === 'Online') setValues((current) => ({ ...current, area: 'Online', address: 'Online' }))
    if (key === 'lessonFormat' && value === 'In-person') setValues((current) => ({ ...current, area: '', address: '' }))
  }
  function validate() {
    const next = {}
    if (!service) next.service = 'Choose a service.'
    if (!values.customerName.trim()) next.customerName = 'Enter your name.'
    if (!/^\+?[0-9\s()-]{8,18}$/.test(values.phone.trim())) next.phone = 'Enter a valid phone number.'
    for (const field of fields) {
      const value = answers[field.key]
      if (field.required && String(value ?? '').trim() === '') next[`answer.${field.key}`] = 'Please complete this field.'
      if (field.type === 'number' && value && Number(value) < Number(field.min || 0)) next[`answer.${field.key}`] = `Enter a value of at least ${field.min || 1}.`
      if (field.type === 'date' && value && value < minDate) next[`answer.${field.key}`] = 'Choose today or a future date.'
    }
    if (values.budget && (!Number.isFinite(Number(values.budget)) || Number(values.budget) <= 0)) next.budget = 'Enter a positive budget.'
    if (!onlineLesson && (!values.state || values.state !== (provider.state || 'Lagos'))) next.area = 'Choose the state where this provider operates.'
    if (!onlineLesson && !values.area.trim()) next.area = 'Enter a service town or neighbourhood.'
    if (!onlineLesson && !values.address.trim()) next.address = 'Add an address or nearby landmark.'
    setErrors(next)
    return Object.keys(next).length === 0
  }
  async function submit(event) {
    event.preventDefault()
    if (submitLock.current || !validate()) return
    submitLock.current = true
    setSubmitting(true); setSubmitError('')
    const requestDate = answers.eventDate || answers.date || ''
    const description = answers.attention || answers.requestDetails || service?.description || service?.name || 'Service request'
    try {
      const booking = await createBooking({ ...values, date: requestDate, service: service.name, serviceCategory: category, servicePrice: service.pricingType === 'quote' ? null : Number(service.price), pricingType: service.pricingType, description, answers, providerId: provider.id })
      navigate(`/booking-confirmation/${booking.id}`)
    } catch (error) { setSubmitError(error.message || 'Your request could not be saved. Please try again.') }
    finally { submitLock.current = false; setSubmitting(false) }
  }
  if (provider === undefined) return <main className="page-shell"><div className="loading-state" role="status">Loading artisan…</div></main>
  if (!provider) return <main className="page-shell"><div className="empty-state"><h1>Artisan not found</h1><p>This listing may have been removed.</p><Link className="button button-primary" to="/providers">Choose another artisan</Link></div></main>
  const firstName = provider.name.split(' ')[0]
  const systemFields = fields.filter((field) => field.type !== 'date')
  const whenFields = fields.filter((field) => field.type === 'date')
  const danger = String(answers.safetyConcern || answers.urgent || '').startsWith('Yes')
  const renderField = (field) => <SchemaField key={field.key} field={field} value={answers[field.key] || ''} error={errors[`answer.${field.key}`]} onChange={(value) => changeAnswer(field.key, value)} />
  return <main className="page-shell">
    <Link className="back-link" to={`/providers/${provider.id}`} state={{ returnTo: location.state?.returnTo }}><ChevronLeft size={18} aria-hidden="true" />{provider.name}&apos;s profile</Link>
    <header className="page-heading"><h1>Send {firstName} a request</h1><p>Describe the job. Nothing is booked yet: {firstName} first says whether they are available.</p></header>
    <div className="booking-layout">
      <form className="booking-form" onSubmit={submit} noValidate>
        {submitError && <p className="notice notice-error" role="alert">{submitError}</p>}
        <section className="form-section" aria-labelledby="section-system">
          <h2 id="section-system">About the job</h2>
          <Field label="Service" name="service" value={values.service} error={errors.service} onChange={changeValue} as="select"><option value="">Choose a service</option>{provider.services.map((item) => <option key={item.id || item.name} value={item.id || item.name}>{item.name} ({formatServicePrice(item)})</option>)}</Field>
          {service?.description && <p className="form-help" style={{ margin: 0 }}>{service.description}</p>}
          {service && systemFields.map(renderField)}
          {danger && <div className="notice notice-danger" role="alert"><TriangleAlert size={18} aria-hidden="true" /><span><strong>If there is a safety risk, switch off power or water at the main if it is safe to do so.</strong> Keep people away from sparks, burning smells or flooding. Mention it in your request so the artisan comes prepared.</span></div>}
        </section>
        <section className="form-section" aria-labelledby="section-where">
          <h2 id="section-where">Where</h2>
          <div><LocationFields state={values.state} area={values.area} disabled={onlineLesson} onChange={(value) => { setValues((current) => ({ ...current, ...value })); setErrors((current) => ({ ...current, area: '' })) }} />{errors.area && <p className="small-error" role="alert">{errors.area}</p>}</div>
          <Field label={onlineLesson ? 'Session location' : 'Street address or nearby landmark'} name="address" value={values.address} error={errors.address} onChange={changeValue} autoComplete="street-address" disabled={onlineLesson} placeholder={onlineLesson ? 'Online' : '14 Adeola Street, near the filling station'} />
        </section>
        <section className="form-section" aria-labelledby="section-when">
          <h2 id="section-when">When</h2>
          <div className="form-grid two-up">
            {service && whenFields.map(renderField)}
            <label className="form-field"><span className="field-label">Time of day <span className="field-optional">(optional)</span></span><select name="time" value={values.time} onChange={changeValue}><option value="">Agree with the artisan</option>{times.map((time) => <option key={time}>{time}</option>)}</select></label>
          </div>
        </section>
        <section className="form-section" aria-labelledby="section-you">
          <h2 id="section-you">How to reach you</h2>
          <div className="form-grid two-up">
            <Field label="Your name" name="customerName" value={values.customerName} error={errors.customerName} onChange={changeValue} autoComplete="name" />
            <Field label="Phone number" name="phone" type="tel" value={values.phone} error={errors.phone} onChange={changeValue} placeholder="0803 123 4567" autoComplete="tel" inputMode="tel" />
          </div>
        </section>
        <div className="booking-submit">
          <p className="form-help">Sending a request is free. If {firstName} is available, you can choose to pay the {formatMoney(getConnectionFee().amount)} connection fee to see each other's phone numbers and chat. You agree the job price directly. Saved in this browser for this prototype.</p>
          <button type="submit" className="button button-primary button-block" disabled={submitting}>{submitting ? 'Sending…' : 'Send request'}</button>
        </div>
      </form>
      <aside className="summary-card panel" aria-label="Your request">
        <h2>{provider.name}</h2>
        <p className="muted" style={{ marginBottom: 12 }}>{provider.area}, Lagos</p>
        <div className="summary-line"><span>Service</span><strong>{service?.name || 'Choose a service'}</strong></div>
        <div className="summary-line"><span>Price</span><strong>{service ? formatServicePrice(service) : 'Varies'}</strong></div>
        <div className="summary-line"><span>Availability</span><strong>{provider.availability}</strong></div>
        <p className="form-help" style={{ marginTop: 12, marginBottom: 0 }}>Your preferred date is a request, not a confirmed appointment.</p>
      </aside>
    </div>
  </main>
}

function SchemaField({ field, value, error, onChange }) {
  const id = `answer-${field.key}`
  const sharedProps = { id, value, min: field.min, placeholder: field.placeholder, onChange: (event) => onChange(event.target.value), 'aria-required': field.required || undefined, 'aria-invalid': Boolean(error), 'aria-describedby': error ? `${id}-error` : undefined }
  const control = field.type === 'select'
    ? <select {...sharedProps}><option value="">Choose an option</option>{field.options?.map((option) => <option key={option} value={option}>{option}</option>)}</select>
    : field.type === 'textarea'
      ? <textarea {...sharedProps} />
      : <input {...sharedProps} type={field.type} />
  return <div className={`form-field schema-field ${error ? 'has-error' : ''}`}><label htmlFor={id}>{field.label}{!field.required && <span className="field-optional"> (optional)</span>}</label>{control}{error && <span className="field-error" id={`${id}-error`} role="alert">{error}</span>}</div>
}

function Field({ label, name, value, error, onChange, as = 'input', className = '', children, ...props }) {
  const id = `field-${name}`
  const controlProps = { id, name, value, onChange, 'aria-invalid': Boolean(error), 'aria-describedby': error ? `${id}-error` : undefined, ...props }
  const control = as === 'select' ? <select {...controlProps}>{children}</select> : as === 'textarea' ? <textarea {...controlProps} /> : <input {...controlProps} />
  return <div className={`form-field ${className} ${error ? 'has-error' : ''}`}><label htmlFor={id}>{label}</label>{control}{error && <span className="field-error" id={`${id}-error`} role="alert">{error}</span>}</div>
}

export function BookingConfirmationPage() {
  const { id } = useParams()
  // Set by the payment pages after the server checked a payment.
  const paymentMessage = useLocation().state?.paymentMessage
  const [booking, setBooking] = useState(undefined)
  const [error, setError] = useState('')
  const [cancelling, setCancelling] = useState(false)
  const refresh = () => getBooking(id).then(setBooking).catch((problem) => setError(problem.message))
  async function cancel() {
    if (!window.confirm('Cancel this request? The artisan will no longer see it as open.')) return
    setCancelling(true)
    try { await updateBookingStatus(id, 'cancelled'); await refresh() } catch (problem) { setError(problem.message) } finally { setCancelling(false) }
  }
  useEffect(() => { let live = true; const load = () => getBooking(id).then((item) => { if (live) setBooking(item) }).catch((problem) => { if (live) setError(problem.message) }); load(); window.addEventListener('storage', load); window.addEventListener('service-hub-requests-changed', load); return () => { live = false; window.removeEventListener('storage', load); window.removeEventListener('service-hub-requests-changed', load) } }, [id])
  if (error) return <main className="page-shell"><p role="alert" className="notice notice-error">{error}</p></main>
  if (booking === undefined) return <main className="page-shell"><div className="loading-state" role="status">Loading request…</div></main>
  if (!booking) return <main className="page-shell"><div className="empty-state"><h1>Request not found</h1><Link className="button button-primary" to="/bookings">My requests</Link></div></main>
  const { index, stopped } = stageFor(booking)
  const canCancel = ['pending', 'available'].includes(booking.status)
  return <main className="page-shell status-page">
    <Link className="back-link" to="/bookings"><ChevronLeft size={18} aria-hidden="true" />My requests</Link>
    <header className="status-head">
      <h1>{stopped ? statusLabel(booking.status) : ['Request sent', 'You have a reply', 'Connected', 'Job done'][index]}</h1>
      <p className="muted" style={{ margin: 0 }}>{booking.service} · {booking.area || 'Lagos'}</p>
      <span className="status-ref">Reference {booking.id}</span>
    </header>
    {paymentMessage && <p className={`notice ${booking.status === 'connected' ? 'notice-success' : ''}`} role="status">{paymentMessage}</p>}
    <RequestProgress booking={booking} />
    <div className="next-step" role="status"><strong>What happens next</strong><p>{nextStepMessage(index, stopped, booking)}</p></div>
    <RequestConnection booking={booking} onRefresh={refresh} />
    <div className="confirmation-details" style={{ marginTop: 20 }}><Info label="Artisan" value={booking.providerName} /><Info label="Service" value={booking.service} /><Info label="Preferred date" value={formatDate(booking.date)} /><Info label="Area" value={booking.area || 'To be agreed'} /></div>
    <div className="confirmation-actions">
      {USE_MOCK && booking.providerId?.startsWith('p-') && <Link className="button button-outline" to={`/demo-provider?provider=${encodeURIComponent(booking.providerId)}`}>Open demo artisan workspace</Link>}
      <Link className="text-link" to="/providers">Find another artisan</Link>
      {canCancel && <button type="button" className="danger-link" disabled={cancelling} onClick={cancel}>{cancelling ? 'Cancelling…' : 'Cancel request'}</button>}
    </div>
  </main>
}

// Plain-English guidance under the status meter, one line per stage.
// Plain-English guidance under the status meter, one line per stage.
function nextStepMessage(index, stopped, booking) {
  const fee = formatMoney(booking.connectionFee?.amount ?? getConnectionFee().amount)
  if (stopped) return booking.status === 'declined' ? 'This artisan can’t take the job. No fee is due. Try another artisan near you.' : 'You cancelled this request. No fee is due.'
  return [
    'The artisan will reply soon. Asking is free and your number stays private.',
    `Connect for ${fee} to get their number and chat. Only if you want to continue.`,
    'Agree the job, time and price in the chat. Pay the artisan directly.',
    'The artisan marked the job as done.',
  ][index]
}

export function BookingsPage() {
  const [bookings, setBookings] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const [tab, setTab] = useState('active')
  const [busyId, setBusyId] = useState('')
  async function refresh() { try { setBookings(await getBookings()); setError('') } catch (problem) { setError(problem.message) } }
  useEffect(() => { let live = true; const load = () => getBookings().then((items) => { if (live) setBookings(items) }).catch((problem) => { if (live) setError(problem.message) }).finally(() => { if (live) setLoading(false) }); load(); window.addEventListener('storage', load); window.addEventListener('service-hub-requests-changed', load); return () => { live = false; window.removeEventListener('storage', load); window.removeEventListener('service-hub-requests-changed', load) } }, [])
  const visible = useMemo(() => bookings.filter((item) => tab === 'completed' ? item.jobStatus === 'completed' : tab === 'closed' ? ['cancelled', 'declined', 'refunded'].includes(item.status) : !['cancelled', 'declined', 'refunded'].includes(item.status) && item.jobStatus !== 'completed'), [bookings, tab])
  async function cancel(item) { setBusyId(item.id); try { await updateBookingStatus(item.id, 'cancelled'); await refresh() } catch (problem) { setError(problem.message) } finally { setBusyId('') } }
  return <main className="page-shell"><header className="page-heading"><h1>My requests</h1><p>See where each request has reached, and chat with the artisan once you are connected.</p></header><div className="booking-tabs" role="tablist" aria-label="Filter requests">{[['active', 'Active'], ['completed', 'Completed'], ['closed', 'Closed']].map(([value, label]) => <button type="button" role="tab" aria-selected={tab === value} key={value} onClick={() => setTab(value)}>{label}</button>)}</div>{error && <p role="alert" className="small-error">{error}</p>}{loading ? <div className="loading-state" role="status">Loading requests…</div> : visible.length ? <div className="booking-list">{visible.map((item) => <BookingCard key={item.id} booking={item} onCancel={() => cancel(item)} cancelBusy={busyId === item.id} onRefresh={refresh} />)}</div> : <div className="empty-state"><h2>{`No ${tab} requests`}</h2><p>When you send a request, it shows up here with its progress.</p><Link to="/providers" className="button button-primary">Find an artisan</Link></div>}</main>
}

export function BookingCard({ booking, onCancel, cancelBusy = false, providerMode = false, actionsDisabled = false, onStatusChange, onRefresh }) {
  const fields = getRequestFields(booking.serviceCategory || booking.provider?.category).filter((field) => booking.answers?.[field.key] != null && String(booking.answers[field.key]).trim())
  return <article className="booking-card panel request-card"><div className="booking-card-head"><div><h3>{providerMode ? booking.service : <Link to={`/booking-confirmation/${booking.id}`}>{booking.service}</Link>}</h3><p>{providerMode ? 'Customer request' : booking.providerName}, {booking.area || 'area to be agreed'}</p></div><span className={`status-pill ${booking.status}`}>{statusLabel(booking.status, providerMode ? 'artisan' : 'customer')}</span></div>{!providerMode && <RequestProgress booking={booking} compact />}<div className="booking-card-info"><span><CalendarDays size={14} />{formatDate(booking.date)}</span>{booking.time && <span><Clock3 size={14} />{booking.time}</span>}<span><MapPin size={14} />{providerMode && !booking.communicationAvailable ? booking.area : booking.address || booking.area || 'Location to be agreed'}</span></div><p className="booking-description">{booking.description}</p>{booking.budget && <p className="form-help">Customer budget: ₦{Number(booking.budget).toLocaleString('en-NG')}</p>}{fields.length > 0 && <dl className="booking-answer-list">{fields.map((field) => <div key={field.key}><dt>{field.label}</dt><dd>{field.type === 'date' ? formatDate(booking.answers[field.key]) : booking.answers[field.key]}</dd></div>)}</dl>}
    {providerMode && booking.status === 'pending' && <><p className="form-help">Responding is free. The customer's phone number and exact address stay private until they pay the connection fee. Saying you are available does not confirm the job.</p><div className="status-actions"><button className="button button-primary" disabled={actionsDisabled} onClick={() => onStatusChange(booking, 'available')}>Available to discuss</button><button className="button button-outline" disabled={actionsDisabled} onClick={() => onStatusChange(booking, 'declined')}>Decline</button></div></>}
    <RequestConnection booking={booking} providerMode={providerMode} onRefresh={onRefresh} />
    {!providerMode && ['pending', 'available'].includes(booking.status) && onCancel && <div className="booking-card-actions"><button type="button" className="button button-danger button-small" disabled={cancelBusy} onClick={onCancel}>{cancelBusy ? 'Cancelling...' : 'Cancel request'}</button></div>}
    {booking.communicationAvailable && <p className="form-help">Job: {statusLabel(booking.jobStatus || 'not_agreed')}</p>}
    {providerMode && booking.status === 'connected' && <div className="status-actions">{booking.jobStatus === 'accepted' && <button className="button button-outline button-small" disabled={actionsDisabled} onClick={() => onStatusChange(booking, 'in_progress')}>Mark in progress</button>}{booking.jobStatus === 'in_progress' && <button className="button button-outline button-small" disabled={actionsDisabled} onClick={() => onStatusChange(booking, 'completed')}>Mark job done</button>}</div>}
  </article>
}
function Info({ label, value }) { return <div><span>{label}</span><strong>{value}</strong></div> }
