import { useEffect, useRef, useState } from 'react'
import { getProviderRequests, respondToRequest, updateBookingStatus } from '../services/api.js'
import { BookingCard } from '../pages/BookingPages.jsx'

export default function ProviderRequests({ providerId }) {
  const [requests, setRequests] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState('')
  const lock = useRef(false)
  async function load() { setRequests(await getProviderRequests(providerId)) }
  useEffect(() => {
    let live = true
    const refresh = () => getProviderRequests(providerId).then((items) => { if (live) setRequests(items) }).catch((problem) => { if (live) setError(problem.message) })
    refresh(); window.addEventListener('storage', refresh); window.addEventListener('service-hub-requests-changed', refresh)
    return () => { live = false; window.removeEventListener('storage', refresh); window.removeEventListener('service-hub-requests-changed', refresh) }
  }, [providerId])
  async function respond(item, status) {
    if (lock.current) return
    lock.current = true; setBusy(item.id); setError('')
    try { if (['available', 'declined'].includes(status)) await respondToRequest(providerId, item.id, status); else await updateBookingStatus(item.id, status, { providerId }); await load() } catch (problem) { setError(problem.message) } finally { lock.current = false; setBusy('') }
  }
  return <section className="provider-request-hub"><div className="provider-free-summary panel"><h2>Check-up requests</h2><p style={{ margin: 0 }}>Say whether you are available for each request, or decline. Responding is free. The customer's phone number and address appear once they pay the connection fee.</p></div>{error && <p className="small-error" role="alert">{error}</p>}{!requests ? <div className="loading-state">Loading requests…</div> : requests.length ? <div className="provider-request-list">{requests.map((item) => <BookingCard key={item.id} booking={item} providerMode actionsDisabled={Boolean(busy)} onStatusChange={respond} onRefresh={load} />)}</div> : <div className="empty-state panel">New check-up requests from customers in your areas will appear here.</div>}</section>
}
