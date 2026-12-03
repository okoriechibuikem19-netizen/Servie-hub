import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import DemoModeBanner from './DemoModeBanner.jsx'
import ReviewPanel from './ReviewPanel.jsx'
import { USE_MOCK } from '../services/auth.js'
import { CircleCheck, Lock, Phone, Send } from 'lucide-react'
import { getRequestContact, getRequestMessages, requestConnectionRefund, sendRequestMessage, simulateConnectionPayment, updateBookingStatus } from '../services/api.js'
import { formatMoney, initials } from '../utils/format.js'

// Everything about contact and chat for one request.
// Before the fee is paid: the artisan's reply as a card (connect, wait, or declined).
// After: a private chat with both phone numbers, plus support if the artisan goes quiet.
export default function RequestConnection({ booking, providerMode = false, onRefresh }) {
  const [contact, setContact] = useState(null)
  const [messages, setMessages] = useState([])
  const [text, setText] = useState('')
  const [reason, setReason] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const lock = useRef(false)
  const navigate = useNavigate()
  // One id per message being written: a resend after a network error is stored once.
  const draftId = useRef(crypto.randomUUID())
  const actor = providerMode ? { role: 'provider', providerId: booking.providerId } : { role: 'customer' }
  const fee = booking.connectionFee || { amount: 0, enabled: false }
  const price = formatMoney(fee.amount)
  const artisanName = booking.provider?.name || booking.providerName || 'The artisan'
  const artisanFirst = artisanName.split(' ')[0]
  useEffect(() => {
    if (!booking.communicationAvailable) return undefined
    let live = true
    const currentActor = providerMode ? { role: 'provider', providerId: booking.providerId } : { role: 'customer' }
    const load = () => Promise.all([getRequestContact(booking.id, currentActor), getRequestMessages(booking.id, currentActor)]).then(([details, items]) => { if (live) { setContact(details); setMessages(items) } }).catch((problem) => { if (live) setError(problem.message) })
    load(); window.addEventListener('storage', load); window.addEventListener('service-hub-requests-changed', load)
    // Server mode: check for new messages every 10 seconds while the chat is open (and the tab is visible).
    const poll = USE_MOCK ? null : window.setInterval(() => { if (!document.hidden) load() }, 10000)
    return () => { live = false; if (poll) window.clearInterval(poll); window.removeEventListener('storage', load); window.removeEventListener('service-hub-requests-changed', load) }
  }, [booking.id, booking.providerId, booking.communicationAvailable, providerMode])
  async function act(operation) {
    if (lock.current) return
    lock.current = true; setBusy(true); setError('')
    try { await operation(); await onRefresh?.() } catch (problem) { setError(problem.message) } finally { lock.current = false; setBusy(false) }
  }
  // API mode returns where to pay: our demo checkout page, or Paystack (another site).
  async function connect() {
    const result = await simulateConnectionPayment(booking.id)
    const target = result?.redirectTo
    if (!target) return
    if (target.demoMode) navigate(`/demo-checkout/${encodeURIComponent(target.reference)}`)
    else window.location.assign(target.checkoutUrl)
  }
  const errorLine = error && <p role="alert" className="small-error">{error}</p>

  // ---- Before connecting ---------------------------------------------------
  if (!booking.communicationAvailable) {
    // A new request already shows "Available to discuss / Decline" with its own explanation.
    if (providerMode && booking.status === 'pending') return errorLine || null
    if (providerMode) return <section className="connection-gate">
      <p>{booking.status === 'available' ? <><strong>You said you&apos;re available.</strong> The customer&apos;s number, address and the chat open if they pay the {price} connection fee. Replying cost you nothing.</>
        : booking.status === 'declined' ? 'You declined this request.'
        : booking.status === 'cancelled' ? 'The customer cancelled this request.'
        : booking.status === 'refunded' ? 'The connection fee was refunded to the customer. The chat is closed.'
        : booking.status === 'archived' ? 'Past request kept for your records.'
        : 'Say whether you are free. The customer’s number and address stay private until they connect.'}</p>
      {errorLine}
    </section>

    const head = <div className="reply-head"><span className="avatar" aria-hidden="true">{initials(artisanName)}</span><div><h3>{artisanName}</h3><p>{booking.serviceCategory} · {booking.provider?.area || booking.area}</p></div></div>
    if (booking.status === 'available' && !booking.provider) return <section className="reply-card is-muted">{head}<p style={{ margin: 0 }}>This artisan&apos;s profile is no longer available. No connection fee is due.</p></section>
    if (booking.status === 'available') return <section className="reply-card is-highlight" aria-label={`Reply from ${artisanName}`}>
      {head}
      <p className="reply-message">{artisanFirst} is available for your job.</p>
      <button type="button" className="button button-primary button-block" disabled={busy} onClick={() => act(() => connect())}>{busy ? 'Connecting…' : `Connect for ${price}`}</button>
      <p className="reply-perks"><span>Get their number + chat</span><span>Money back if they ghost you</span></p>
      {fee.demoMode && <DemoModeBanner />}
      <p className="pay-note"><Lock size={14} aria-hidden="true" /><span>{fee.demoMode ? 'Payments are simulated for now and will be handled securely by Paystack.' : 'Payment is handled securely by Paystack.'} The fee is not {artisanFirst}&apos;s price; you agree that directly.</span></p>
      {errorLine}
    </section>
    if (booking.status === 'refunded') return <section className="connection-gate"><p>Connection fee refunded. The chat for this request is closed.</p></section>
    if (booking.status === 'declined') return <section className="reply-card is-muted" aria-label={`Reply from ${artisanName}`}>{head}<p style={{ margin: 0 }}>Declined. {artisanFirst} can&apos;t take this job. No fee is due.</p></section>
    return <section className="connection-gate"><p>{booking.status === 'cancelled' ? 'You cancelled this request. No fee is due.'
      : booking.status === 'archived' ? 'Past request kept for your records.'
      : `Waiting for ${artisanFirst} to reply. Your number stays private.`}</p>{errorLine}</section>
  }

  // ---- Connected: chat ------------------------------------------------------
  const otherName = contact?.name || (providerMode ? 'Customer' : artisanName)
  const jobAgreed = ['accepted', 'in_progress', 'completed'].includes(booking.jobStatus)
  const paidDemo = booking.connection?.state === 'simulated_confirmed'
  return <section className="chat request-conversation" aria-label={`Chat with ${otherName}`}>
    <div className="chat-head">
      <span className="avatar" aria-hidden="true">{initials(otherName)}</span>
      <div><strong>{otherName}</strong><span>{providerMode ? 'Customer' : booking.serviceCategory}</span></div>
      {contact?.phone ? <a className="icon-button" href={`tel:${contact.phone}`} aria-label={`Call ${otherName}`}><Phone size={20} aria-hidden="true" /></a> : null}
    </div>
    <div className="connected-banner"><CircleCheck size={16} aria-hidden="true" />Connected
      {contact?.phone ? <a href={`tel:${contact.phone}`}>{contact.phone}</a> : <span>No phone number added. Use the chat.</span>}
      {contact?.email && <a href={`mailto:${contact.email}`}>{contact.email}</a>}
      {providerMode && contact?.address && <span>{contact.address}</span>}
      {paidDemo && <span>Fee paid (simulated)</span>}
    </div>
    <ol className="chat-log" aria-label="Messages">
      {messages.length ? messages.map((message) => <li key={message.id} className={`bubble ${(message.mine ?? message.role === actor.role) ? 'out' : 'in'}`}><span>{message.role === 'provider' ? 'Artisan' : 'Customer'}</span><p>{message.body}</p></li>)
        : <li className="chat-empty">Say hello and agree the job, the time and the price.</li>}
    </ol>
    <div className="agree-bar">
      {booking.jobStatus === 'completed' ? <span><strong>Job done.</strong> Thanks for using Service Hub.</span>
        : booking.jobStatus === 'in_progress' ? <><span><strong>Job in progress.</strong></span><button type="button" className="button button-primary button-small" disabled={busy} onClick={() => act(() => updateBookingStatus(booking.id, 'completed', providerMode ? { providerId: booking.providerId } : {}))}>Mark job done</button></>
        : jobAgreed ? <><span><strong>Job agreed.</strong> Pay the artisan directly, as agreed.</span><button type="button" className="button button-outline button-small" disabled={busy} onClick={() => act(() => updateBookingStatus(booking.id, 'in_progress', providerMode ? { providerId: booking.providerId } : {}))}>Mark job started</button></>
        : <><span>Agreed on price and time?</span><button type="button" className="button button-primary button-small" disabled={busy} onClick={() => act(() => updateBookingStatus(booking.id, 'accepted', providerMode ? { providerId: booking.providerId } : {}))}>Mark agreed</button></>}
    </div>
    {!USE_MOCK && booking.jobStatus === 'completed' && <ReviewPanel booking={booking} providerMode={providerMode} />}
    <form className="chat-input" onSubmit={(event) => { event.preventDefault(); act(async () => { setMessages(await sendRequestMessage(booking.id, actor, text, draftId.current)); draftId.current = crypto.randomUUID(); setText('') }) }}>
      <label className="sr-only" htmlFor={`message-${booking.id}`}>Message</label>
      <textarea id={`message-${booking.id}`} value={text} onChange={(event) => setText(event.target.value)} maxLength={2000} required placeholder="Type a message" />
      <button className="icon-button" disabled={busy || !text.trim()} aria-label="Send message"><Send size={18} aria-hidden="true" /><span className="sr-only">Send message</span></button>
    </form>
    <p className="chat-note">{USE_MOCK ? 'Prototype: messages are saved in this browser only.' : 'Only you and the other person can read this chat.'}</p>
    {errorLine}
    {!providerMode && booking.status === 'connected' && fee.enabled && <details className="connection-support" style={{ margin: '0 14px 14px' }}><summary>Artisan not replying? Get support</summary><p className="form-help">{USE_MOCK ? 'Ask for a review of your connection fee. In this demo the request stays in this browser: it has not reached the team, and no refund is issued automatically.' : 'If the artisan has not engaged since you connected, ask us to review it. Our team checks the chat and replies by email. Your chat stays open while we look. If we refund, the fee goes back to how you paid.'}</p><form onSubmit={(event) => { event.preventDefault(); act(() => requestConnectionRefund(booking.id, reason)) }}><label className="form-field"><span className="field-label">What happened?</span><textarea value={reason} onChange={(event) => setReason(event.target.value)} minLength={10} maxLength={2000} required placeholder="I connected on Monday and the artisan has not replied." /></label><button className="button button-outline button-small" disabled={busy}>Save support request</button></form><Link className="text-link" to={`/contact?request=${encodeURIComponent(booking.id)}`}>Contact us</Link></details>}
    {booking.status === 'refund_required' && <div className="notice" style={{ margin: '0 14px 14px' }}>{USE_MOCK ? 'Support review requested. This demo saved it locally; no refund has been processed.' : (providerMode ? 'The customer asked our team to review this connection. Keep talking here; we will email you both.' : 'Our team is reviewing this. Your chat stays open. We will email you the outcome. No refund has been made yet.')}</div>}
    {booking.status === 'refunded' && <div className="notice" style={{ margin: '0 14px 14px' }}>Connection fee refunded.</div>}
  </section>
}
