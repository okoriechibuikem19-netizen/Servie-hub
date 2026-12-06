import { useEffect, useState } from 'react'
import { onServerWaking } from '../services/http.js'

// The free backend sleeps after 15 minutes without visitors; waking it takes
// about a minute. Instead of an error, people see this calm notice while
// http.js waits and retries. It disappears as soon as the server answers.
export default function ServerWakeBanner() {
  const [waking, setWaking] = useState(false)
  useEffect(() => onServerWaking(setWaking), [])
  if (!waking) return null
  return <div className="wake-banner" role="status" aria-live="polite">
    <span className="wake-spinner" aria-hidden="true" />
    <div><strong>Waking up the server, please wait…</strong> This free demo sleeps when nobody has used it for a while. It takes about a minute, and then everything is quick again.</div>
  </div>
}
