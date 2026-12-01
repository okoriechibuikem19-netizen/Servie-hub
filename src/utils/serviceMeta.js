import { AirVent, Droplets, PaintRoller, SprayCan, Wrench, Zap } from 'lucide-react'

// Icon and one-line description for each launch service (lucide stroke icons,
// shown green on a green tint). Unknown categories fall back to a wrench.
const meta = {
  Electrician: { icon: Zap, blurb: 'Sockets, wiring, faults' },
  Plumber: { icon: Droplets, blurb: 'Leaks, taps, pumps' },
  'AC technician': { icon: AirVent, blurb: 'Servicing, gas, repairs' },
  Cleaner: { icon: SprayCan, blurb: 'Deep and regular cleans' },
  Painter: { icon: PaintRoller, blurb: 'Rooms, exteriors, touch-ups' },
}

export function serviceIcon(category) {
  return meta[category]?.icon || Wrench
}

export function serviceBlurb(category) {
  return meta[category]?.blurb || ''
}

// Short shorthand for search chips: "AC technician" reads as "AC".
export function shortServiceName(category) {
  return category === 'AC technician' ? 'AC' : category
}

// "Available today" → "Free today", shown as a green badge on artisan cards.
export function availabilityBadge(availability) {
  if (availability === 'Available today') return 'Free today'
  if (availability === 'Available this week') return 'Free this week'
  return availability || ''
}
