import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { TriangleAlert } from 'lucide-react'
import { checkRefund, decideCase, getServerFee, getSupportQueue, refundOrder } from '../services/api.js'
import { formatMoney } from '../utils/format.js'

const caseLabel = {
  open: 'Open',
  resolved_no_refund: 'Closed, no refund',
  refund_processing: 'Refund in progress',
  refund_failed: 'Refund failed',
  refunded: 'Refunded',
}

// "The artisan didn't respond" reviews. A refund goes through the payment
// provider; "Refunded" only appears after the provider confirms it.
export default function AdminSupportPage() {
  const [queue, setQueue] = useState(null)
  const [simulated, setSimulated] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState('')
  const lock = useRef(false)
  const load = () => getSupportQueue().then(setQueue).catch((problem) => setError(problem.message))
  useEffect(() => { load(); getServerFee().then((fee) => setSimulated(Boolean(fee.demoMode))).catch(() => {}) }, [])

  async function act(id, operation) {
    if (lock.current) return
    lock.current = true; setBusy(id); setError('')
    try { await operation(); await load() } catch (problem) { setError(problem.message) } finally { lock.current = false; setBusy('') }
  }

  if (!queue) return <p role={error ? 'alert' : 'status'}>{error || 'Loading…'}</p>
  const refundLine = (refund) => `${simulated ? 'Simulated refund' : 'Refund'} ${formatMoney(refund.amountKobo / 100)}: ${refund.status}${refund.lastError ? ` (${refund.lastError})` : ''}`
  return <section className="admin-section">
    {simulated && <p className="demo-banner"><TriangleAlert size={16} aria-hidden="true" /><span><strong>Simulated payments.</strong> Refunds here go to the demo gateway; no real money moves.</span></p>}
    {error && <p role="alert" className="notice notice-error">{error}</p>}
    <h2>“The artisan didn’t respond” reviews</h2>
    {queue.cases.length === 0 && <p className="muted">No reviews yet.</p>}
    {queue.cases.map((item) => <article key={item.id} className="panel admin-case">
      <div className="admin-row-head"><div><strong>{caseLabel[item.status] || item.status}</strong> <span className="muted">· request <Link to={`/booking-confirmation/${item.requestId}`}>{item.requestId.slice(0, 8)}</Link> · {new Date(item.createdAt).toLocaleString()}</span></div></div>
      <p className="admin-evidence">{item.hoursSinceConnected} h after connecting · {item.artisanMessages} message(s) from the artisan</p>
      <blockquote>{item.reason}</blockquote>
      {item.decisionNote && <p className="form-help">Note: {item.decisionNote}</p>}
      {item.refund && <p className="form-help">{refundLine(item.refund)}</p>}
      <div className="admin-actions">
        {['open', 'refund_failed'].includes(item.status) && <button type="button" className="button button-primary button-small" disabled={Boolean(busy)} onClick={() => act(item.id, () => decideCase(item.id, 'refund', window.prompt('Note for the record (optional)') || ''))}>{item.status === 'refund_failed' ? 'Retry refund' : 'Approve refund'}</button>}
        {item.status === 'open' && <button type="button" className="button button-outline button-small" disabled={Boolean(busy)} onClick={() => act(item.id, () => decideCase(item.id, 'no_refund', window.prompt('Why no refund? (emailed to the customer)') || ''))}>Deny refund</button>}
        {item.status === 'refund_processing' && <button type="button" className="button button-outline button-small" disabled={Boolean(busy)} onClick={() => act(item.id, () => checkRefund(item.orderId))}>Check with provider</button>}
      </div>
    </article>)}
    <h2>Paid after the request was cancelled</h2>
    {queue.refundsDue.length === 0 && <p className="muted">Nothing to refund.</p>}
    {queue.refundsDue.map((order) => <article key={order.id} className="panel admin-case">
      <p>{formatMoney(order.amountKobo / 100)} · request {order.requestId.slice(0, 8)} · {order.problem}</p>
      <div className="admin-actions"><button type="button" className="button button-primary button-small" disabled={Boolean(busy)} onClick={() => act(order.id, () => refundOrder(order.id))}>Refund</button></div>
    </article>)}
  </section>
}
