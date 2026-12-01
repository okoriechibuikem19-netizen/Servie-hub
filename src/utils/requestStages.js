// Progress of a request, shared by the progress bar and the status page.
//
// Marketplace flow: the customer sends a request → the artisan replies
// (available or declined) → the customer pays the connection fee (simulated in
// demo mode) and they chat → the artisan marks the job done.

// The stages a request moves through, in order.
export const requestStages = ['Sent', 'Replies', 'Connected', 'Done']

// Which stage a request has reached (0-based), and whether it stopped early.
export function stageFor(booking) {
  if (['declined', 'cancelled'].includes(booking.status)) return { index: booking.status === 'declined' ? 1 : 0, stopped: true }
  if ((booking.jobStatus || 'not_agreed') === 'completed') return { index: 3, stopped: false }
  if (booking.communicationAvailable || ['connected', 'refund_required', 'refunded'].includes(booking.status)) return { index: 2, stopped: false }
  if (booking.status === 'available') return { index: 1, stopped: false }
  return { index: 0, stopped: false }
}
