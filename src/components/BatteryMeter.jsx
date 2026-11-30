import { requestStages, stageFor } from '../utils/requestStages.js'

// The site's signature element: square charge segments, like the LEDs on an
// inverter's front panel. Pure HTML/CSS, no images.

const SEGMENTS = 10

// One battery reading: a time, a row of segments and a value.
// `from` is how full the row starts before draining to `level` (0–100) on load.
function MeterRow({ time, level, from = 100, delay = 0, label }) {
  const lit = Math.round((level / 100) * SEGMENTS)
  const startLit = Math.round((from / 100) * SEGMENTS)
  return <div className="meter-row">
    <span className="meter-time">{time}</span>
    <span className="meter-segments" aria-hidden="true">
      {Array.from({ length: SEGMENTS }, (_, index) => {
        const on = index < lit
        const drains = !on && index < startLit
        return <span key={index} className={`meter-seg ${on ? 'is-on' : ''} ${drains ? 'drains' : ''}`} style={drains ? { '--delay': `${delay + (startLit - index) * 70}ms` } : undefined} />
      })}
    </span>
    <span className={`meter-value ${level === 0 ? 'is-off' : ''}`}>{label ?? `${level}%`}</span>
  </div>
}

// Home page hero: the night most customers know too well.
export function NightMeter() {
  return <div className="night-meter" role="img" aria-label="A typical night: battery at 82% at 9pm, 30% at 1am, and the inverter off at 2:40am.">
    <MeterRow time="9pm" level={82} from={82} />
    <MeterRow time="1am" level={30} from={82} delay={500} />
    <MeterRow time="2:40am" level={0} from={30} delay={1300} label="off" />
  </div>
}

// Booking status: each stage of the request fills one segment.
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
