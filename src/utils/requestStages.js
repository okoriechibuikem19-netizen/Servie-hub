// Progress of a check-up request, shared by the status meter and status page.

// The stages a check-up request moves through, in order.
export const requestStages = ['Sent', 'Accepted', 'Visit agreed', 'On site', 'Done']

// Which stage a request has reached (0-based), and whether it stopped early.
export function stageFor(booking) {
  if (['declined', 'cancelled'].includes(booking.status)) return { index: 0, stopped: true }
  const job = booking.jobStatus || 'not_agreed'
  if (job === 'completed') return { index: 4, stopped: false }
  if (job === 'in_progress') return { index: 3, stopped: false }
  if (job === 'accepted') return { index: 2, stopped: false }
  if (booking.communicationAvailable || ['connected', 'refund_required', 'refunded'].includes(booking.status)) return { index: 1, stopped: false }
  return { index: 0, stopped: false }
}
