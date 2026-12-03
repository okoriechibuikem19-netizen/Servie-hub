import { useEffect, useRef, useState } from 'react'
import { Link, NavLink, Outlet } from 'react-router-dom'
import { ShieldCheck, TriangleAlert } from 'lucide-react'
import { useAuth } from '../context/authState.js'
import { USE_MOCK } from '../services/auth.js'
import { getAdminArtisans, getAdminStats, getAuditTrail, getContactMessages, markContactHandled, setArtisanPublished, setArtisanVerification } from '../services/api.js'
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
  if (USE_MOCK) return <main className="page-shell"><div className="empty-state"><h1>Admin</h1><p>The admin area needs the real backend (VITE_USE_MOCK=false).</p></div></main>
  if (!user?.isAdmin) return <main className="page-shell"><div className="empty-state"><h1>Staff only</h1><p>This area is for Service Hub staff.</p><Link className="button button-primary" to="/">Home</Link></div></main>
  return <main className="page-shell admin-shell">
    <header className="admin-head"><ShieldCheck size={22} aria-hidden="true" /><div><h1>Admin</h1><p className="muted">Every action here is recorded with your name.</p></div></header>
    <nav className="chip-row admin-tabs" aria-label="Admin sections">
      <NavLink end className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin">Overview</NavLink>
      <NavLink className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin/artisans">Artisans</NavLink>
      <NavLink className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin/support">Support &amp; refunds</NavLink>
      <NavLink className={({ isActive }) => `chip${isActive ? ' is-active' : ''}`} to="/admin/messages">Messages</NavLink>
    </nav>
    <Outlet />
  </main>
}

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
