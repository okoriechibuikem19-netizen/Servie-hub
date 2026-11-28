// Which service categories customers can see and book right now.
//
// Every category still exists in categories.js (with its request questions),
// so turning one back on is a one-line change here. Later phases, for example:
//   'Generator servicing', 'Electrician', 'AC technician'
export const SOLAR_CATEGORY = 'Solar check-up & repair'

export const enabledCategories = Object.freeze([SOLAR_CATEGORY])

export function isCategoryEnabled(category) {
	return enabledCategories.includes(category)
}
