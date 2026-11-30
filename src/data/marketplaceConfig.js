// connectionFeeEnabled: the old "pay to unlock contact" model. Off for the solar
// service: a technician accepting a request opens contact and messaging directly.
// Paystack payments for the check-up and repair quote will replace it.
export const marketplaceConfig = Object.freeze({ connectionFee: 1000, currency: 'NGN', connectionFeeEnabled: false })
