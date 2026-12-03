import { TriangleAlert } from 'lucide-react'

// Shown on every payment screen while the simulated gateway is on.
export default function DemoModeBanner() {
  return <p className="demo-banner" role="note"><TriangleAlert size={16} aria-hidden="true" /><span><strong>Demo mode – no real money is taken.</strong> Payments are simulated until Paystack is switched on.</span></p>
}
