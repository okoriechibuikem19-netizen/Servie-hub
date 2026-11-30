// Which service categories customers can see and book right now.
//
// Every category still exists in categories.js (with its request questions),
// so turning one back on is a one-line change here. Later phases, for example:
//   'Generator servicing', 'Electrician', 'AC technician'
export const SOLAR_CATEGORY = 'Solar check-up & repair'

// The fixed price of the standard solar health check, in naira.
// Placeholder until pricing is confirmed. Used by the home page and demo data.
export const CHECKUP_PRICE = 15000

export const enabledCategories = Object.freeze([SOLAR_CATEGORY])

export function isCategoryEnabled(category) {
	return enabledCategories.includes(category)
}
