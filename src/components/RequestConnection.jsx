import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { MessageSquare, ShieldCheck } from 'lucide-react'
import { getRequestContact, getRequestMessages, requestConnectionRefund, sendRequestMessage, simulateConnectionPayment } from '../services/api.js'
import { formatMoney } from '../utils/format.js'

export default function RequestConnection({ booking, providerMode = false, onRefresh }) {
  const [contact, setContact] = useState(null)
  const [messages, setMessages] = useState([])
  const [text, setText] = useState('')
  const [reason, setReason] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const lock = useRef(false)
  const actor = providerMode ? { role: 'provider', providerId: booking.providerId } : { role: 'customer' }
  useEffect(() => {
  if (!booking.communicationAvailable) return undefined
    let live = true
    const currentActor = providerMode ? { role: 'provider', providerId: booking.providerId } : { role: 'customer' }
    const load = () => Promise.all([getRequestContact(booking.id, currentActor), getRequestMessages(booking.id, currentActor)]).then(([details, items]) => { if (live) { setContact(details); setMessages(items) } }).catch((problem) => { if (live) setError(problem.message) })
    load(); window.addEventListener('storage', load); window.addEventListener('service-hub-requests-changed', load)
    return () => { live = false; window.removeEventListener('storage', load); window.removeEventListener('service-hub-requests-changed', load) }
  }, [booking.id, booking.providerId, booking.communicationAvailable, providerMode])
  async function act(operation) {
    if (lock.current) return
    lock.current = true; setBusy(true); setError('')
    try { await operation(); await onRefresh?.() } catch (problem) { setError(problem.message) } finally { lock.current = false; setBusy(false) }
  }
  if (!providerMode && booking.status === 'available' && !booking.provider) return <section className="connection-gate"><p>This provider profile is no longer available. No connection fee is requested.</p></section>
  if (!booking.communicationAvailable) return <section className="connection-gate">
    {booking.status === 'available' ? <><span className="eyebrow">Provider available to discuss</span><h3>{providerMode ? 'Waiting for the customer to continue' : `Connect for ${formatMoney(booking.connectionFee.amount)}`}</h3><p>{providerMode ? 'You have responded for free. Contact and messaging open only after the customer confirms the Service Hub connection fee.' : 'This Service Hub fee pays for the introduction. It is not the service fee charged by the provider, a job deposit or payment for completed work. Agree the final service price separately.'}</p>{!providerMode && <><p className="simulation-note">Illustrative prototype fee, not validated pricing. This action simulates confirmation; no money is collected.</p><button type="button" className="button button-primary" disabled={busy} onClick={() => act(() => simulateConnectionPayment(booking.id))}>{busy ? 'Simulating...' : 'Simulate payment'}</button><span className="fee-choice-note">You can choose not to continue. No charge occurs automatically.</span></>}</> : <p>{booking.status === 'archived' ? 'Historical request retained. No new connection fee is requested for this record.' : booking.status === 'declined' ? 'The provider declined. No connection fee is due.' : booking.status === 'cancelled' ? 'This request was cancelled. No connection fee is due.' : 'The request is free. Contact and messaging remain private while you wait for the response from the provider.'}</p>}
    {error && <p role="alert" className="small-error">{error}</p>}
  </section>
  return <section className="connection-area"><div className="connection-area-heading"><ShieldCheck size={20} /><div><strong>Connection confirmed</strong><span>Payment simulated. No real money was collected.</span></div></div>{contact && <div className="connection-contact"><h3>{providerMode ? 'Customer contact' : 'Provider contact'}</h3><strong>{contact.name}</strong>{contact.phone && <a href={`tel:${contact.phone}`}>{contact.phone}</a>}{contact.email && <a href={`mailto:${contact.email}`}>{contact.email}</a>}{contact.address && <span>{contact.address}</span>}{!contact.phone && !contact.email && <span>No contact details added. Use the conversation below.</span>}</div>}
    <div className="request-conversation"><h3><MessageSquare size={16} />Conversation</h3><p className="form-help">Discuss the job and agree the final service price separately. Messages stay in this browser.</p><ol className="conversation-log">{messages.map((message) => <li key={message.id} className={message.role === actor.role ? 'own-message' : ''}><span>{message.role === 'provider' ? 'Provider' : 'Customer'}</span><p>{message.body}</p></li>)}</ol><form onSubmit={(event) => { event.preventDefault(); act(async () => { setMessages(await sendRequestMessage(booking.id, actor, text)); setText('') }) }}><label className="form-field"><span className="field-label">Message</span><textarea value={text} onChange={(event) => setText(event.target.value)} maxLength={2000} required placeholder="Discuss the service, timing or scope" /></label><button className="button button-primary button-small" disabled={busy || !text.trim()}>{busy ? 'Saving...' : 'Save message locally'}</button></form></div>
    {!providerMode && booking.status === 'connected' && <details className="connection-support"><summary>Provider not engaging? Get support</summary><p>Request a support / refund review. In this demo, the request is saved locally and has not reached the team. No automatic refund is issued.</p><form onSubmit={(event) => { event.preventDefault(); act(() => requestConnectionRefund(booking.id, reason)) }}><label className="form-field"><span className="field-label">What happened?</span><textarea value={reason} onChange={(event) => setReason(event.target.value)} minLength={10} maxLength={2000} required /></label><button className="button button-outline button-small" disabled={busy}>Save support / refund request locally</button></form><Link className="text-link" to={`/contact?request=${encodeURIComponent(booking.id)}`}>Contact us</Link></details>}
    {booking.status === 'refund_required' && <div className="notice">Support / refund review required. This demo saved the issue locally; no refund has been processed.{!providerMode && <Link to={`/contact?request=${encodeURIComponent(booking.id)}`}>Contact us</Link>}</div>}
    {booking.status === 'refunded' && <div className="notice">Connection fee refunded.</div>}{error && <p role="alert" className="small-error">{error}</p>}
  </section>
}
