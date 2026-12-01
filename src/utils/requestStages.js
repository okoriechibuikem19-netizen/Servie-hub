// Progress of a request, shared by the status meter and the status page.
//
// Marketplace flow: the customer sends a request → the artisan says they are
// available → the customer pays the connection fee (simulated in demo mode) →
// they agree the job → the artisan marks it done.

// The stages a request moves through, in order.
export const requestStages = ['Sent', 'Available', 'Connected', 'Job agreed', 'Done']

// Which stage a request has reached (0-based), and whether it stopped early.
export function stageFor(booking) {
  if (['declined', 'cancelled'].includes(booking.status)) return { index: 0, stopped: true }
  const job = booking.jobStatus || 'not_agreed'
  if (job === 'completed') return { index: 4, stopped: false }
  if (job === 'accepted' || job === 'in_progress') return { index: 3, stopped: false }
  if (booking.communicationAvailable || ['connected', 'refund_required', 'refunded'].includes(booking.status)) return { index: 2, stopped: false }
  if (booking.status === 'available') return { index: 1, stopped: false }
  return { index: 0, stopped: false }
}
