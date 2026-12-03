import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { checkRefund, decideCase, getSupportQueue, refundOrder } from '../services/api.js'
import { USE_MOCK } from '../services/auth.js'
import { formatMoney } from '../utils/format.js'

const caseLabel = {
  open: 'Open',
  resolved_no_refund: 'Closed, no refund',
  refund_processing: 'Refund in progress',
  refund_failed: 'Refund failed',
  refunded: 'Refunded',
}

// Support staff (ADMIN) only. The server checks the role on every call;
// everyone else gets 403 and sees "Staff only".
export default function AdminSupportPage() {
  const [queue, setQueue] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState('')
  const lock = useRef(false)
  const load = () => getSupportQueue().then(setQueue).catch((problem) => setError(problem.status === 403 ? 'Staff only.' : problem.message))
  useEffect(() => { if (!USE_MOCK) load() }, [])

  async function act(id, operation) {
    if (lock.current) return
    lock.current = true; setBusy(id); setError('')
    try { await operation(); await load() } catch (problem) { setError(problem.message) } finally { lock.current = false; setBusy('') }
  }

  if (USE_MOCK) return <main className="page-shell"><div className="empty-state"><h1>Support queue</h1><p>Needs the real backend (VITE_USE_MOCK=false).</p></div></main>
  if (!queue) return <main className="page-shell"><p role={error ? 'alert' : 'status'}>{error || 'Loading…'}</p></main>
  return <main className="page-shell admin-support">
    <h1>Support queue</h1>
    {error && <p role="alert" className="notice notice-error">{error}</p>}
    <section aria-labelledby="cases-title">
      <h2 id="cases-title">Reviews of paid connections</h2>
      {queue.cases.length === 0 && <p className="muted">No reviews yet.</p>}
      {queue.cases.map((item) => <article key={item.id} className="panel admin-case">
        <p><strong>{caseLabel[item.status] || item.status}</strong> · request <Link to={`/booking-confirmation/${item.requestId}`}>{item.requestId.slice(0, 8)}</Link> · {new Date(item.createdAt).toLocaleString()}</p>
        <p className="admin-evidence">{item.hoursSinceConnected} h after connecting · {item.artisanMessages} message(s) from the artisan</p>
        <blockquote>{item.reason}</blockquote>
        {item.refund && <p className="form-help">Refund {formatMoney(item.refund.amountKobo / 100)}: {item.refund.status}{item.refund.lastError ? ` (${item.refund.lastError})` : ''}</p>}
        <div className="admin-actions">
          {['open', 'refund_failed'].includes(item.status) && <button type="button" className="button button-primary button-small" disabled={Boolean(busy)} onClick={() => act(item.id, () => decideCase(item.id, 'refund', window.prompt('Note for the record (optional)') || ''))}>{item.status === 'refund_failed' ? 'Retry refund' : 'Refund'}</button>}
          {item.status === 'open' && <button type="button" className="button button-outline button-small" disabled={Boolean(busy)} onClick={() => act(item.id, () => decideCase(item.id, 'no_refund', window.prompt('Why no refund? (emailed to the customer)') || ''))}>No refund</button>}
          {item.status === 'refund_processing' && <button type="button" className="button button-outline button-small" disabled={Boolean(busy)} onClick={() => act(item.id, () => checkRefund(item.orderId))}>Check refund</button>}
        </div>
      </article>)}
    </section>
    <section aria-labelledby="due-title">
      <h2 id="due-title">Paid after the request was cancelled</h2>
      {queue.refundsDue.length === 0 && <p className="muted">Nothing to refund.</p>}
      {queue.refundsDue.map((order) => <article key={order.id} className="panel admin-case">
        <p>{formatMoney(order.amountKobo / 100)} · request {order.requestId.slice(0, 8)} · {order.problem}</p>
        <button type="button" className="button button-primary button-small" disabled={Boolean(busy)} onClick={() => act(order.id, () => refundOrder(order.id))}>Refund</button>
      </article>)}
    </section>
  </main>
}
