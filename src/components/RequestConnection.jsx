import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { MessageSquare, ShieldCheck } from 'lucide-react'
import { getRequestContact, getRequestMessages, requestConnectionRefund, sendRequestMessage, simulateConnectionPayment } from '../services/api.js'
import { formatMoney } from '../utils/format.js'

// What each side sees about contact and chat for one request:
// before the fee is paid → a gate (pay, wait, or "nothing due");
// after → both contacts and a private conversation, plus support if the artisan goes quiet.
export default function RequestConnection({ booking, providerMode = false, onRefresh }) {
  const [contact, setContact] = useState(null)
  const [messages, setMessages] = useState([])
  const [text, setText] = useState('')
  const [reason, setReason] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const lock = useRef(false)
  const actor = providerMode ? { role: 'provider', providerId: booking.providerId } : { role: 'customer' }
  const fee = booking.connectionFee || { amount: 0, enabled: false }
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
  const price = formatMoney(fee.amount)

  if (!providerMode && booking.status === 'available' && !booking.provider) return <section className="connection-gate"><p>This artisan&apos;s profile is no longer available. No connection fee is due.</p></section>

  if (!booking.communicationAvailable) return <section className="connection-gate">
    {booking.status === 'available'
      ? (providerMode
        ? <p><strong>You said you&apos;re available.</strong> The customer&apos;s phone number, exact address and the chat open only if they pay the {price} connection fee. Responding cost you nothing.</p>
        : <>
          <h3>Connect for {price}</h3>
          <p>The artisan is available to discuss your job. Pay the Service Hub connection fee to see each other&apos;s phone numbers and chat privately.</p>
          <p className="form-help">This fee pays for the introduction only. It is not the artisan&apos;s price, a deposit or payment for the work; you agree the job price with them directly.</p>
          <p className="form-help"><strong>Demo mode:</strong> no money is taken. The button below simulates a successful payment.</p>
          <button type="button" className="button button-primary" disabled={busy} onClick={() => act(() => simulateConnectionPayment(booking.id))}>{busy ? 'Simulating…' : 'Simulate payment'}</button>
          <p className="form-help" style={{ marginTop: 8, marginBottom: 0 }}>You can choose not to continue. Nothing is charged automatically.</p>
        </>)
      : <p>{booking.status === 'archived' ? 'Past request kept for your records. No connection fee is due.'
        : booking.status === 'declined' ? (providerMode ? 'You declined this request.' : 'The artisan declined. No connection fee is due; you can send a request to someone else.')
        : booking.status === 'cancelled' ? 'This request was cancelled. No connection fee is due.'
        : providerMode ? 'Say whether you are available. The customer’s phone number and exact address stay private until they pay the connection fee.'
        : 'Sending a request is free. Your phone number and address stay private while you wait for the artisan to reply.'}</p>}
    {error && <p role="alert" className="small-error">{error}</p>}
  </section>

  const paidDemo = booking.connection?.state === 'simulated_confirmed'
  return <section className="connection-area">
    <div className="connection-area-heading"><ShieldCheck size={20} aria-hidden="true" /><div><strong>Connected</strong><span>{paidDemo ? 'Connection fee paid (simulated). No real money was collected.' : 'Contact details are now shared.'}</span></div></div>
    {contact && <div className="connection-contact"><h3>{providerMode ? 'Customer contact' : 'Artisan contact'}</h3><strong>{contact.name}</strong>{contact.phone && <a href={`tel:${contact.phone}`}>{contact.phone}</a>}{contact.email && <a href={`mailto:${contact.email}`}>{contact.email}</a>}{contact.address && <span>{contact.address}</span>}{!contact.phone && !contact.email && <span>No phone number or email added. Use the conversation below.</span>}</div>}
    <div className="request-conversation"><h3><MessageSquare size={16} aria-hidden="true" />Conversation</h3><p className="form-help">Agree the job, the timing and the final price directly. Messages stay in this browser in this prototype.</p><ol className="conversation-log">{messages.map((message) => <li key={message.id} className={message.role === actor.role ? 'own-message' : ''}><span>{message.role === 'provider' ? 'Artisan' : 'Customer'}</span><p>{message.body}</p></li>)}</ol><form onSubmit={(event) => { event.preventDefault(); act(async () => { setMessages(await sendRequestMessage(booking.id, actor, text)); setText('') }) }}><label className="form-field"><span className="field-label">Message</span><textarea value={text} onChange={(event) => setText(event.target.value)} maxLength={2000} required placeholder="Can you come on Saturday morning? The gate is on Adeola Street." /></label><button className="button button-primary button-small" disabled={busy || !text.trim()}>{busy ? 'Saving…' : 'Save message locally'}</button></form></div>
    {!providerMode && booking.status === 'connected' && fee.enabled && <details className="connection-support"><summary>Artisan not replying? Get support</summary><p className="form-help">Ask for a review of your connection fee. In this demo the request is saved in this browser only: it has not reached the team, and no refund is issued automatically.</p><form onSubmit={(event) => { event.preventDefault(); act(() => requestConnectionRefund(booking.id, reason)) }}><label className="form-field"><span className="field-label">What happened?</span><textarea value={reason} onChange={(event) => setReason(event.target.value)} minLength={10} maxLength={2000} required placeholder="I paid on Monday and the artisan has not replied." /></label><button className="button button-outline button-small" disabled={busy}>Save support request</button></form><p><Link className="text-link" to={`/contact?request=${encodeURIComponent(booking.id)}`}>Contact us</Link></p></details>}
    {booking.status === 'refund_required' && <div className="notice">Support review requested. This demo saved it locally; no refund has been processed.{!providerMode && <> <Link to={`/contact?request=${encodeURIComponent(booking.id)}`}>Contact us</Link></>}</div>}
    {booking.status === 'refunded' && <div className="notice">Connection fee refunded.</div>}{error && <p role="alert" className="small-error">{error}</p>}
  </section>
}
