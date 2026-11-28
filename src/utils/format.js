const moneyFormatter = new Intl.NumberFormat('en-NG', { style: 'currency', currency: 'NGN', maximumFractionDigits: 0 })
const dateFormatter = new Intl.DateTimeFormat('en-NG', { day: 'numeric', month: 'short', year: 'numeric' })

export const formatMoney = (amount) => moneyFormatter.format(amount)
export const formatServicePrice = (service) => service?.pricingType === 'quote' ? 'Quote required' : `${service?.pricingType === 'starting' ? 'From ' : ''}${formatMoney(Number(service?.price || 0))}`
export const formatStartingPrice = (provider) => provider?.startingPrice == null ? 'Quote required' : formatMoney(provider.startingPrice)
export const formatDate = (date) => { const parsed = date ? new Date(`${date}T12:00:00`) : null; return parsed && !Number.isNaN(parsed.getTime()) ? dateFormatter.format(parsed) : 'Date to be agreed' }
export const initials = (name) => name.split(' ').map((part) => part[0]).slice(0, 2).join('').toUpperCase()
export const statusLabel = (status) => ({ archived: 'Historical request', not_agreed: 'Not yet agreed', pending: 'Awaiting provider response', available: 'Available to discuss', connected: 'Connection confirmed', declined: 'Provider declined', cancelled: 'Customer cancelled', refund_required: 'Support / refund review required', refunded: 'Refunded', accepted: 'Job agreed', in_progress: 'In progress', completed: 'Completed' }[status] ?? status)
