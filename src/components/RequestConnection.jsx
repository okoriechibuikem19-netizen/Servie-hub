import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { MessageSquare, ShieldCheck } from 'lucide-react'
import { getRequestContact, getRequestMessages, sendRequestMessage } from '../services/api.js'

export default function RequestConnection({ booking, providerMode = false, onRefresh }) {
  const [contact, setContact] = useState(null)
  const [messages, setMessages] = useState([])
  const [text, setText] = useState('')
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
  if (!booking.communicationAvailable) return <section className="connection-gate">
    <p>{booking.status === 'archived' ? 'Historical request retained for your records.' : booking.status === 'declined' ? (providerMode ? 'You declined this request.' : 'The technician declined this request. You can send a request to another technician.') : booking.status === 'cancelled' ? 'This request was cancelled.' : providerMode ? 'Accept the request to see the customer’s contact details and exact address.' : 'Waiting for the technician to accept. Your contact details and address stay private until then.'}</p>
    {error && <p role="alert" className="small-error">{error}</p>}
  </section>
  return <section className="connection-area"><div className="connection-area-heading"><ShieldCheck size={20} /><div><strong>Request accepted</strong><span>{providerMode ? 'The customer’s contact details are shared with you below.' : 'Your contact details are shared with the technician.'}</span></div></div>{contact && <div className="connection-contact"><h3>{providerMode ? 'Customer contact' : 'Provider contact'}</h3><strong>{contact.name}</strong>{contact.phone && <a href={`tel:${contact.phone}`}>{contact.phone}</a>}{contact.email && <a href={`mailto:${contact.email}`}>{contact.email}</a>}{contact.address && <span>{contact.address}</span>}{!contact.phone && !contact.email && <span>No contact details added. Use the conversation below.</span>}</div>}
    <div className="request-conversation"><h3><MessageSquare size={16} />Conversation</h3><p className="form-help">Agree the visit time and any access details. Messages stay in this browser in this prototype.</p><ol className="conversation-log">{messages.map((message) => <li key={message.id} className={message.role === actor.role ? 'own-message' : ''}><span>{message.role === 'provider' ? 'Provider' : 'Customer'}</span><p>{message.body}</p></li>)}</ol><form onSubmit={(event) => { event.preventDefault(); act(async () => { setMessages(await sendRequestMessage(booking.id, actor, text)); setText('') }) }}><label className="form-field"><span className="field-label">Message</span><textarea value={text} onChange={(event) => setText(event.target.value)} maxLength={2000} required placeholder="e.g. Is Saturday morning okay? The inverter is in the store room." /></label><button className="button button-primary button-small" disabled={busy || !text.trim()}>{busy ? 'Saving...' : 'Save message locally'}</button></form></div>
    {!providerMode && booking.status === 'connected' && <p className="form-help">Need help with this request? <Link className="text-link" to={`/contact?request=${encodeURIComponent(booking.id)}`}>Contact us</Link></p>}
    {booking.status === 'refund_required' && <div className="notice">Earlier support review saved for this historical request.{!providerMode && <Link to={`/contact?request=${encodeURIComponent(booking.id)}`}>Contact us</Link>}</div>}
    {booking.status === 'refunded' && <div className="notice">Historical request: refunded.</div>}{error && <p role="alert" className="small-error">{error}</p>}
  </section>
}
