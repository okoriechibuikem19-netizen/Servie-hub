import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router-dom'
import { Lock } from 'lucide-react'
import DemoModeBanner from '../components/DemoModeBanner.jsx'
import { completeDemoCheckout, getDemoCheckout, verifyPayment } from '../services/api.js'
import { formatMoney } from '../utils/format.js'

const outcomeMessage = {
  confirmed: 'Payment confirmed. You are now connected.',
  failed: 'The payment failed. Nothing was taken. You can try again.',
  refund_pending: 'This request was cancelled before the payment went through, so the fee will be refunded.',
  review_required: 'We are checking this payment. You won’t be charged again.',
  checkout_pending: 'The payment is not complete yet.',
}

// The simulated gateway's checkout page (payments.provider=simulated).
// The buttons only tell the pretend gateway what happened. The server then
// checks the payment exactly as it would with Paystack.
export function DemoCheckoutPage() {
  const { reference } = useParams()
  const navigate = useNavigate()
  const [checkout, setCheckout] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState('')
  const lock = useRef(false)
  useEffect(() => { getDemoCheckout(reference).then(setCheckout).catch((problem) => setError(problem.message)) }, [reference])

  async function finish(success) {
    if (lock.current) return
    lock.current = true; setBusy(success ? 'success' : 'failure'); setError('')
    try {
      const status = await completeDemoCheckout(reference, success)
      navigate(`/booking-confirmation/${checkout.requestId}`, { state: { paymentMessage: outcomeMessage[status.state] || '' } })
    }
    catch (problem) { setError(problem.message) }
    finally { lock.current = false; setBusy('') }
  }

  if (error && !checkout) return <main className="page-shell checkout-shell"><div className="empty-state"><h1>Checkout not found</h1><p>{error}</p><Link className="button button-primary" to="/bookings">My requests</Link></div></main>
  if (!checkout) return <main className="page-shell checkout-shell"><p>Loading checkout…</p></main>
  const open = checkout.current && checkout.orderStatus === 'checkout_pending'
  return <main className="page-shell checkout-shell">
    <section className="panel checkout-panel" aria-labelledby="checkout-title">
      <DemoModeBanner />
      <h1 id="checkout-title">Connect with {checkout.providerName}</h1>
      <dl className="checkout-summary">
        <div><dt>Service</dt><dd>{checkout.service}</dd></div>
        <div><dt>Area</dt><dd>{checkout.area}</dd></div>
        <div><dt>Connection fee</dt><dd><strong>{formatMoney(checkout.amount)}</strong></dd></div>
      </dl>
      <p className="form-help">The fee pays for the introduction: you both get each other’s number and a private chat. It is not the artisan’s price for the job.</p>
      {open ? <div className="checkout-actions">
        <button type="button" className="button button-primary button-block" disabled={Boolean(busy)} onClick={() => finish(true)}>{busy === 'success' ? 'Checking payment…' : 'Simulate success'}</button>
        <button type="button" className="button button-outline button-block" disabled={Boolean(busy)} onClick={() => finish(false)}>{busy === 'failure' ? 'Checking…' : 'Simulate failure'}</button>
      </div> : <p className="notice">{outcomeMessage[checkout.orderStatus] || 'This checkout is closed.'} <Link to={`/booking-confirmation/${checkout.requestId}`}>Back to your request</Link></p>}
      <p className="pay-note"><Lock size={14} aria-hidden="true" /><span>The server sets the price and checks every payment itself. Clicking a button here cannot connect you on its own.</span></p>
      {error && <p role="alert" className="small-error">{error}</p>}
    </section>
  </main>
}

// Paystack sends the customer back here (?reference=…). We ask the server to
// verify with Paystack; the webhook may already have done it.
export function PaymentReturnPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const [error, setError] = useState('')
  const reference = params.get('reference') || params.get('trxref') || ''
  useEffect(() => {
    if (!reference) return
    verifyPayment(reference)
      .then((status) => navigate(`/booking-confirmation/${status.requestId}`, { replace: true, state: { paymentMessage: outcomeMessage[status.state] || '' } }))
      .catch((problem) => setError(problem.message))
  }, [reference, navigate])
  return <main className="page-shell checkout-shell"><div className="empty-state">
    <h1>{error ? 'We could not check the payment' : 'Checking your payment…'}</h1>
    <p>{error || (reference ? 'This takes a moment. Please don’t pay again.' : 'No payment reference was given.')}</p>
    {(error || !reference) && <Link className="button button-primary" to="/bookings">My requests</Link>}
  </div></main>
}
