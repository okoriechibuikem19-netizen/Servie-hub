import { useEffect, useState } from 'react'
import { USE_MOCK } from '../services/auth.js'
import { Link, useSearchParams } from 'react-router-dom'
import ProviderRequests from '../components/ProviderRequests.jsx'
import { getDemoProviders, selectDemoProvider, leaveDemoProvider } from '../services/api.js'

export default function DemoProviderWorkspace() {
  if (!USE_MOCK) return <DemoOnly />
  return <DemoWorkspace />
}

// The real backend has no shared demo artisan logins: artisans reply from their own account.
function DemoOnly() {
  return <main className="page-shell"><div className="empty-state"><h1>Demo artisan workspace</h1><p>This only exists in the offline demo. Artisans reply to requests from their own account in the artisan workspace.</p><Link className="button button-primary" to="/provider">Artisan workspace</Link></div></main>
}

function DemoWorkspace() {
  const [params, setParams] = useSearchParams()
  const [providers, setProviders] = useState([])
  const [selectedId, setSelectedId] = useState('')
  const [error, setError] = useState('')
  const initialId = params.get('provider') || 'p-emeka'
  useEffect(() => {
    let live = true
    getDemoProviders().then((items) => {
      if (!live) return
      const id = items.some((item) => item.id === initialId) ? initialId : items[0]?.id
      selectDemoProvider(id)
      setProviders(items); setSelectedId(id)
    }).catch((problem) => { if (live) setError(problem.message) })
    return () => { live = false; leaveDemoProvider() }
  }, [initialId])
  function choose(event) { setParams({ provider: event.target.value }, { replace: true }) }
  return <main className="page-shell"><header className="workspace-top"><div className="page-heading"><h1>Demo artisan workspace</h1><p>Act as one of the demo artisans to see your own requests from their side. Other registered customers’ requests stay separate.</p></div><Link className="button button-outline" to="/bookings">Back to my requests</Link></header><section className="panel management-panel"><label className="form-field">Demo artisan<select aria-label="Demo provider" value={selectedId} onChange={choose} disabled={!providers.length}>{providers.map((provider) => <option key={provider.id} value={provider.id}>{provider.name} · {provider.category}</option>)}</select></label><p className="form-help">Choose Available to discuss, go to My requests to simulate the connection fee, then come back here to chat as the artisan.</p></section>{error ? <p className="small-error" role="alert">{error}</p> : selectedId ? <ProviderRequests key={selectedId} providerId={selectedId} /> : <p role="status">Loading demo providers…</p>}</main>
}
