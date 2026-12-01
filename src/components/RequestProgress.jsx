import { requestStages, stageFor } from '../utils/requestStages.js'

// Four-step progress bar for a request: Sent, Replies, Connected, Done.
// Steps up to the current one are green; a declined or cancelled request turns red.
export default function RequestProgress({ booking, compact = false }) {
  const { index, stopped } = stageFor(booking)
  return <ol className={`progress-steps ${stopped ? 'is-stopped' : ''} ${compact ? 'is-compact' : ''}`} aria-label="Request progress">
    {requestStages.map((label, position) => <li key={label} className={position <= index ? 'is-on' : ''} aria-current={position === index ? 'step' : undefined}>
      <span className="progress-bar" aria-hidden="true" />
      <span className="progress-label">{label}{position === index && stopped ? ' (stopped)' : ''}</span>
    </li>)}
  </ol>
}
