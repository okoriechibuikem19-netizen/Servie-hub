// The Service Hub connection fee. After an artisan says they are available, the
// customer may pay this fee to unlock both phone numbers and a private chat.
// It pays for the introduction only, not the artisan's work; the job price is
// agreed directly between them. The amount is illustrative and, in production,
// must come from the server (never trusted from the browser).
//
// connectionFeeEnabled: false switches to "accepting a request opens contact
// directly" (used briefly by the solar version; kept so either model works).
export const marketplaceConfig = Object.freeze({ connectionFee: 1000, currency: 'NGN', connectionFeeEnabled: true })
