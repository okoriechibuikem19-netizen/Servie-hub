import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet } from 'react-router-dom'
import { ShieldCheck, TriangleAlert } from 'lucide-react'
import { useAuth } from '../context/authState.js'
import { USE_MOCK } from '../services/auth.js'
import { enableMfa, getAdminArtisans, getAdminStats, getAuditTrail, getContactMessages, getMfaStatus, getPhotosForReview, getReviewsForStaff, markContactHandled, moderatePhoto, setArtisanPublished, setArtisanVerification, setReviewHidden, startMfaSetup, verifyMfa } from '../services/api.js'
import { Stars } from '../components/ReviewPanel.jsx'
import { formatMoney } from '../utils/format.js'

const naira = (kobo) => formatMoney((kobo || 0) / 100)
const when = (value) => (value ? new Date(value).toLocaleString('en-NG', { dateStyle: 'medium', timeStyle: 'short' }) : '')

/** Runs one action at a time and reports its error. */
function useAction() {
  const [busy, setBusy] = useState('')
  const [error, setError] = useState('')
  const lock = useRef(false)
  async function run(id, operation) {
    if (lock.current) return
    lock.current = true; setBusy(id); setError('')
    try { await operation() } catch (problem) { setError(problem.message) } finally { lock.current = false; setBusy('') }
  }
  return { busy, error, setError, run }
}

// ---- layout -------------------------------------------------------------------

// Staff only. Hiding the link is only a convenience: the server refuses every
// admin call from non-admins (403), whatever the browser shows.
export function AdminLayout() {
  const { user } = useAuth()
  const [mfa, setMfa] = useState(null)
  const [mfaError, setMfaError] = useState('')
  const isAdmin = Boolean(user?.isAdmin)
  useEffect(() => { if (!USE_MOCK && isAdmin) getMfaStatus().then(setMfa).catch((problem) => setMfaError(problem.message)) }, [isAdmin])
  if (USE_MOCK) return <main className="page-shell"><div className="empty-state"><h1>Admin</h1><p>The admin area needs the real backend (VITE_USE_MOCK=false).</p></div></main>
  if (!isAdmin) return <main className="page-shell"><div className="empty-state"><h1>Staff only</h1><p>This area is for Service Hub staff.</p><Link className="button button-primary" to="/">Home</Link></div></main>
  const head = <header className="admin-head"><ShieldCheck size={22} aria-hidden="true" /><div><h1>Admin</h1><p className="muted">Every action here is recorded with your name.</p></div></header>
  if (!mfa) return <main className="page-shell admin-shell">{head}<p role={mfaError ? 'alert' : 'status'}>{mfaError || 'Checking…'}</p></main>
  if (mfa.required && !mfa.verified) return <main className="page-shell admin-shell">{head}<TwoStepGate status={mfa} onDone={setMfa} /></main>
  return <main className="page-shell admin-shell">
    {head}
    <nav className="chip-row admin-tabs" aria-label="Admin sections">
      <NavLink end className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin">Overview</NavLink>
      <NavLink className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin/artisans">Artisans</NavLink>
      <NavLink className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin/photos">Photos</NavLink>
      <NavLink className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin/reviews">Reviews</NavLink>
      <NavLink className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin/support">Support &amp; refunds</NavLink>
      <NavLink className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin/messages">Messages</NavLink>
    </nav>
    {!mfa.enabled && <p className="notice">Two-step login is optional here but required in production. <button type="button" className="text-link" onClick={() => setMfa({ ...mfa, required: true, verified: false })}>Set it up now</button></p>}
    <Outlet />
  </main>
}

// ---- two-step login: set up once, then a 6-digit code per login ------------------------

function TwoStepGate({ status, onDone }) {
  const [setup, setSetup] = useState(null)
  const [code, setCode] = useState('')
  const action = useAction()
  const submit = (event) => {
    event.preventDefault()
    action.run('code', async () => onDone(status.enabled ? await verifyMfa(code) : await enableMfa(code)))
  }
  return <section className="panel admin-case mfa-panel" aria-labelledby="mfa-title">
    <h2 id="mfa-title">{status.enabled ? 'Enter your 6-digit code' : 'Set up two-step login'}</h2>
    {!status.enabled && !setup && <>
      <p>Staff sign-ins need a code from an authenticator app (Google Authenticator, Microsoft Authenticator, Authy…) on your phone, so a stolen password alone can&apos;t open the admin area.</p>
      <div className="admin-actions"><button type="button" className="button button-primary" disabled={Boolean(action.busy)} onClick={() => action.run('setup', async () => setSetup(await startMfaSetup()))}>Start set-up</button></div>
    </>}
    {setup && <>
      <p>In your authenticator app choose <strong>Add account → Enter a setup key</strong>, name it “Service Hub”, and type this key (time-based):</p>
      <p className="mfa-secret" aria-label="Setup key">{setup.secret.match(/.{1,4}/g).join(' ')}</p>
      <p className="form-help">Or open this link on your phone: <a href={setup.otpauthUri}>add to authenticator</a>. Keep the key private.</p>
    </>}
    {(status.enabled || setup) && <form className="admin-search" onSubmit={submit}>
      <label className="sr-only" htmlFor="mfa-code">6-digit code</label>
      <input id="mfa-code" inputMode="numeric" autoComplete="one-time-code" pattern="[0-9]{6}" maxLength={6} value={code} onChange={(event) => setCode(event.target.value.replace(/\D/g, ''))} placeholder="123456" required />
      <button className="button button-primary button-small" disabled={Boolean(action.busy) || code.length !== 6}>{status.enabled ? 'Continue' : 'Turn on'}</button>
    </form>}
    {action.error && <p role="alert" className="small-error">{action.error}</p>}
  </section>
}

// ---- photos: staff review uploaded work photos ------------------------------------------

export function AdminPhotos() {
  const [status, setStatus] = useState('unreviewed')
  const [photos, setPhotos] = useState(null)
  const action = useAction()
  const load = () => getPhotosForReview(status).then(setPhotos).catch((problem) => action.setError(problem.message))
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => { load() }, [status])
  const decide = (photo, decision) => action.run(photo.id, async () => {
    const reason = decision === 'reject' ? window.prompt('Why is this photo being removed? (kept in the record)') : ''
    if (decision === 'reject' && !reason) return
    await moderatePhoto(photo.id, decision, reason); await load()
  })
  return <section className="admin-section" aria-labelledby="photos-title">
    <h2 id="photos-title">Work photos</h2>
    <p className="form-help">New uploads appear here. Location data is already removed. Rejecting a photo hides it and takes it off the artisan&apos;s profile.</p>
    <div className="chip-row">{[['unreviewed', 'To review'], ['approved', 'Approved'], ['rejected', 'Rejected']].map(([key, label]) => <button key={key} type="button" className="chip" aria-pressed={status === key} onClick={() => setStatus(key)}>{label}</button>)}</div>
    {action.error && <p role="alert" className="notice notice-error">{action.error}</p>}
    {!photos ? <p role="status">Loading…</p> : photos.length === 0 ? <p className="muted">Nothing here.</p>
      : <div className="admin-photos">{photos.map((photo) => <figure key={photo.id} className="panel admin-photo">
        <img src={workImageSrc(photo.id)} alt="Uploaded work" loading="lazy" />
        <figcaption>
          <span className="admin-evidence">{photo.width} × {photo.height} · {when(photo.createdAt)}{photo.moderationReason ? ` · ${photo.moderationReason}` : ''}</span>
          {status !== 'rejected' && <div className="admin-actions">
            {status === 'unreviewed' && <button type="button" className="button button-outline button-small" disabled={Boolean(action.busy)} onClick={() => decide(photo, 'approve')}>Approve</button>}
            <button type="button" className="button button-danger button-small" disabled={Boolean(action.busy)} onClick={() => decide(photo, 'reject')}>Reject</button>
          </div>}
        </figcaption>
      </figure>)}</div>}
  </section>
}

const workImageSrc = (id) => `/api/v1/work-images/${encodeURIComponent(id)}`

// ---- overview: weekly numbers + recent activity -------------------------------------

export function AdminOverview() {
  const [stats, setStats] = useState(null)
  const [activity, setActivity] = useState([])
  const [error, setError] = useState('')
  useEffect(() => {
    getAdminStats(8).then(setStats).catch((problem) => setError(problem.message))
    getAuditTrail(25).then(setActivity).catch(() => {})
  }, [])
  if (error) return <p role="alert" className="notice notice-error">{error}</p>
  if (!stats) return <p role="status">Loading…</p>
  const total = stats.weeks.reduce((sum, week) => ({ available: sum.available + week.availableReplies, paid: sum.paid + week.paidConnections }), { available: 0, paid: 0 })
  return <section className="admin-section" aria-labelledby="stats-title">
    <h2 id="stats-title">Do people pay? Last 8 weeks</h2>
    {stats.simulatedPayments && <p className="demo-banner"><TriangleAlert size={16} aria-hidden="true" /><span><strong>Simulated payments.</strong> Paid connections and refunds here are demo money, not real income.</span></p>}
    <div className="admin-kpis">
      <div className="panel"><span className="muted">Artisan said “available”</span><strong>{total.available}</strong></div>
      <div className="panel"><span className="muted">Customers who paid</span><strong>{total.paid}</strong></div>
      <div className="panel"><span className="muted">Pay rate</span><strong>{total.available ? `${Math.round((100 * total.paid) / total.available)}%` : '–'}</strong></div>
    </div>
    <div className="admin-table-wrap"><table className="admin-table">
      <thead><tr><th scope="col">Week of</th><th scope="col">Requests</th><th scope="col">Available</th><th scope="col">Declined</th><th scope="col">Paid</th><th scope="col">Pay rate</th><th scope="col">Fees</th><th scope="col">Refunds</th></tr></thead>
      <tbody>{stats.weeks.map((week) => <tr key={week.weekStart}>
        <th scope="row">{new Date(week.weekStart).toLocaleDateString('en-NG', { day: 'numeric', month: 'short' })}</th>
        <td>{week.requests}</td><td>{week.availableReplies}</td><td>{week.declined}</td><td>{week.paidConnections}</td>
        <td>{week.payRatePercent == null ? '–' : `${week.payRatePercent}%`}</td><td>{naira(week.revenueKobo)}</td>
        <td>{week.refunds ? `${week.refunds} (${naira(week.refundedKobo)})` : '0'}</td>
      </tr>)}</tbody>
    </table></div>
    <p className="form-help">Pay rate = customers who paid ÷ times an artisan said they were available, in the same week.</p>
    <h2>Recent admin activity</h2>
    <ol className="admin-activity">{activity.map((event) => <li key={event.id}><span className="muted">{when(event.at)}</span> {event.action === 'admin.request' ? event.resourceType : `${event.action} ${event.resourceType || ''}`}{event.details?.status && event.details.status !== '200' ? ` → ${event.details.status}` : ''}</li>)}</ol>
  </section>
}

// ---- artisans: verify / unverify, unpublish -----------------------------------------

const filters = [['all', 'All'], ['unverified', 'Not verified'], ['published', 'Published'], ['unpublished', 'Unpublished'], ['demo', 'Demo']]

function ArtisanRow({ artisan, onSaved, action }) {
  const v = artisan.verification || {}
  const [checks, setChecks] = useState({ idChecked: Boolean(v.idChecked), guarantorChecked: Boolean(v.guarantorChecked), referencesChecked: Boolean(v.referencesChecked), note: v.note || '' })
  const toggle = (key) => setChecks((current) => ({ ...current, [key]: !current[key] }))
  const saveChecks = () => action.run(`v-${artisan.id}`, async () => { await setArtisanVerification(artisan.id, checks); await onSaved() })
  const publish = (published) => action.run(`p-${artisan.id}`, async () => {
    const reason = published ? '' : window.prompt('Why is this listing being taken down? (kept in the record)')
    if (!published && !reason) return
    await setArtisanPublished(artisan.id, published, reason); await onSaved()
  })
  const verified = v.idChecked && v.guarantorChecked
  return <article className="panel admin-case">
    <div className="admin-row-head">
      <div><strong>{artisan.displayName}</strong> <span className="muted">· {artisan.primaryCategory} · {artisan.baseArea}</span></div>
      <div className="admin-badges">
        <span className={`badge ${artisan.published ? 'badge-green' : 'badge-grey'}`}>{artisan.published ? 'Published' : 'Unpublished'}</span>
        <span className={`badge ${verified ? 'badge-green' : 'badge-grey'}`}>{verified ? 'ID + guarantor checked' : 'Not verified'}</span>
        {artisan.demo && <span className="badge badge-grey">Demo</span>}
      </div>
    </div>
    <p className="admin-evidence">{artisan.ownerEmail ? <a href={`mailto:${artisan.ownerEmail}`}>{artisan.ownerEmail}</a> : 'No owner account (demo)'}{v.verifiedAt ? ` · checks last updated ${when(v.verifiedAt)}` : ''}</p>
    <fieldset className="admin-checks">
      <legend className="sr-only">Checks for {artisan.displayName}</legend>
      {[['idChecked', 'ID checked'], ['guarantorChecked', 'Guarantor checked'], ['referencesChecked', 'References checked']].map(([key, label]) =>
        <label key={key} className="check-label"><input type="checkbox" checked={checks[key]} onChange={() => toggle(key)} /> {label}</label>)}
      <label className="form-field admin-note"><span className="field-label">Note (staff only)</span><input value={checks.note} maxLength={300} onChange={(event) => setChecks((current) => ({ ...current, note: event.target.value }))} placeholder="e.g. NIN seen, guarantor called" /></label>
    </fieldset>
    <div className="admin-actions">
      <button type="button" className="button button-primary button-small" disabled={Boolean(action.busy)} onClick={saveChecks}>{action.busy === `v-${artisan.id}` ? 'Saving…' : 'Save checks'}</button>
      <Link className="button button-outline button-small" to={`/providers/${artisan.id}`}>View profile</Link>
      {artisan.published
        ? <button type="button" className="button button-danger button-small" disabled={Boolean(action.busy)} onClick={() => publish(false)}>Unpublish</button>
        : <button type="button" className="button button-outline button-small" disabled={Boolean(action.busy)} onClick={() => publish(true)}>Publish again</button>}
    </div>
  </article>
}

export function AdminArtisans() {
  const [filter, setFilter] = useState('unverified')
  const [query, setQuery] = useState('')
  const [artisans, setArtisans] = useState(null)
  const action = useAction()
  const load = () => getAdminArtisans(filter, query).then(setArtisans).catch((problem) => action.setError(problem.message))
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => { load() }, [filter])
  return <section className="admin-section" aria-labelledby="artisans-title">
    <h2 id="artisans-title">Artisans</h2>
    <div className="chip-row">{filters.map(([key, label]) => <button key={key} type="button" className="chip" aria-pressed={filter === key} onClick={() => setFilter(key)}>{label}</button>)}</div>
    <form className="admin-search" onSubmit={(event) => { event.preventDefault(); load() }}>
      <label className="sr-only" htmlFor="artisan-search">Search by name</label>
      <input id="artisan-search" value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Search by name" />
      <button className="button button-outline button-small">Search</button>
    </form>
    {action.error && <p role="alert" className="notice notice-error">{action.error}</p>}
    {!artisans ? <p role="status">Loading…</p> : artisans.length === 0 ? <p className="muted">No artisans here.</p>
      : artisans.map((artisan) => <ArtisanRow key={`${artisan.id}-${artisan.published}-${artisan.verification?.verifiedAt || ''}`} artisan={artisan} onSaved={load} action={action} />)}
  </section>
}

// ---- contact messages ------------------------------------------------------------------

export function AdminMessages() {
  const [status, setStatus] = useState('open')
  const [messages, setMessages] = useState(null)
  const action = useAction()
  const load = () => getContactMessages(status).then(setMessages).catch((problem) => action.setError(problem.message))
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => { load() }, [status])
  return <section className="admin-section" aria-labelledby="messages-title">
    <h2 id="messages-title">Contact us messages</h2>
    <div className="chip-row">{[['open', 'To do'], ['handled', 'Handled'], ['all', 'All']].map(([key, label]) => <button key={key} type="button" className="chip" aria-pressed={status === key} onClick={() => setStatus(key)}>{label}</button>)}</div>
    {action.error && <p role="alert" className="notice notice-error">{action.error}</p>}
    {!messages ? <p role="status">Loading…</p> : messages.length === 0 ? <p className="muted">No messages.</p>
      : messages.map((message) => <article key={message.id} className="panel admin-case">
        <div className="admin-row-head"><div><strong>{message.name}</strong> <a href={`mailto:${message.email}`}>{message.email}</a></div>
          <span className={`badge ${message.status === 'handled' ? 'badge-grey' : 'badge-green'}`}>{message.status === 'delivered' ? 'Emailed to team' : message.status === 'received' ? 'Saved, email pending' : 'Handled'}</span></div>
        <p className="admin-evidence">{when(message.createdAt)}{message.requestId ? <> · request <Link to={`/booking-confirmation/${message.requestId}`}>{message.requestId.slice(0, 8)}</Link></> : ''}</p>
        <blockquote>{message.message}</blockquote>
        {message.status !== 'handled' && <div className="admin-actions"><button type="button" className="button button-outline button-small" disabled={Boolean(action.busy)}
          onClick={() => action.run(message.id, async () => { await markContactHandled(message.id); await load() })}>Mark handled</button></div>}
      </article>)}
  </section>
}

// ---- reviews: staff hide abusive ones (the rating is recalculated on the server) ---------------

export function AdminReviews() {
  const [status, setStatus] = useState('low')
  const [reviews, setReviews] = useState(null)
  const action = useAction()
  const load = () => getReviewsForStaff(status).then(setReviews).catch((problem) => action.setError(problem.message))
  // eslint-disable-next-line react-hooks/exhaustive-deps
  useEffect(() => { load() }, [status])
  const toggle = (review, hidden) => action.run(review.requestId, async () => {
    const reason = hidden ? window.prompt('Why is this review hidden? (kept in the record)') : ''
    if (hidden && !reason) return
    await setReviewHidden(review.requestId, hidden, reason); await load()
  })
  return <section className="admin-section" aria-labelledby="reviews-title">
    <h2 id="reviews-title">Reviews</h2>
    <p className="form-help">Hide reviews that are abusive, fake or share personal details. The artisan&apos;s rating is recalculated straight away.</p>
    <div className="chip-row">{[['low', '1–2 stars'], ['visible', 'All visible'], ['hidden', 'Hidden']].map(([key, label]) => <button key={key} type="button" className="chip" aria-pressed={status === key} onClick={() => setStatus(key)}>{label}</button>)}</div>
    {action.error && <p role="alert" className="notice notice-error">{action.error}</p>}
    {!reviews ? <p role="status">Loading…</p> : reviews.length === 0 ? <p className="muted">No reviews here.</p>
      : reviews.map((review) => <article key={review.requestId} className="panel admin-case">
        <div className="admin-row-head"><div><Stars rating={review.rating} /> <strong>{review.authorName}</strong> <span className="muted">· <Link to={`/providers/${review.providerId}`}>artisan profile</Link> · {when(review.createdAt)}</span></div>
          {review.hidden && <span className="badge badge-grey">Hidden: {review.hiddenReason}</span>}</div>
        {review.comment && <blockquote>{review.comment}</blockquote>}
        {review.reply && <p className="form-help">Artisan replied: {review.reply.text}</p>}
        <div className="admin-actions">{review.hidden
          ? <button type="button" className="button button-outline button-small" disabled={Boolean(action.busy)} onClick={() => toggle(review, false)}>Show again</button>
          : <button type="button" className="button button-danger button-small" disabled={Boolean(action.busy)} onClick={() => toggle(review, true)}>Hide</button>}</div>
      </article>)}
  </section>
}
