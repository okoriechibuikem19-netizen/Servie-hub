import { requestStages, stageFor } from '../utils/requestStages.js'

// Request progress shown as a row of segments that fill as the request moves on:
// Sent → Available → Connected → Job agreed → Done. Pure HTML/CSS, no images.
export function StatusMeter({ booking, compact = false }) {
  const { index, stopped } = stageFor(booking)
  return <ol className={`status-meter ${stopped ? 'is-stopped' : ''} ${compact ? 'is-compact' : ''}`} aria-label="Request progress">
    {requestStages.map((label, position) => {
      const done = position <= index
      return <li key={label} className={done ? 'is-on' : ''} aria-current={position === index ? 'step' : undefined}>
        <span className="status-meter-seg" aria-hidden="true" />
        <span className="status-meter-label">{label}{position === index && stopped ? ' (stopped)' : ''}</span>
      </li>
    })}
  </ol>
}
