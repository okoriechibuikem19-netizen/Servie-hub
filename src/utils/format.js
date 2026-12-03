const moneyFormatter = new Intl.NumberFormat('en-NG', { style: 'currency', currency: 'NGN', maximumFractionDigits: 0 })
const dateFormatter = new Intl.DateTimeFormat('en-NG', { day: 'numeric', month: 'short', year: 'numeric' })

export const formatMoney = (amount) => moneyFormatter.format(amount)
export const formatServicePrice = (service) => service?.pricingType === 'quote' ? 'Quote required' : `${service?.pricingType === 'starting' ? 'From ' : ''}${formatMoney(Number(service?.price || 0))}`
export const formatStartingPrice = (provider) => provider?.startingPrice == null ? 'Quote required' : formatMoney(provider.startingPrice)
export const formatDate = (date) => { const parsed = date ? new Date(`${date}T12:00:00`) : null; return parsed && !Number.isNaN(parsed.getTime()) ? dateFormatter.format(parsed) : 'Date to be agreed' }
export const initials = (name) => name.split(' ').map((part) => part[0]).slice(0, 2).join('').toUpperCase()
// Labels that depend on who is reading: the artisan did not cancel, the customer did.
const artisanLabels = { cancelled: 'Customer cancelled', declined: 'You declined', available: 'You said available', pending: 'Needs your reply' }
export const statusLabel = (status, viewer = 'customer') => (viewer === 'artisan' && artisanLabels[status]) || ({ archived: 'Past request', not_agreed: 'Not agreed yet', pending: 'Waiting for a reply', available: 'Available to discuss', connected: 'Connected', declined: 'Artisan declined', cancelled: 'You cancelled', refund_required: 'Support review requested', refunded: 'Refunded', accepted: 'Job agreed', in_progress: 'Job in progress', completed: 'Job done' }[status] ?? status)
