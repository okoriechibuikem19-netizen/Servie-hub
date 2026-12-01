// Which service categories customers can see and book right now.
//
// Every category still exists in categories.js (with its request questions),
// so turning one on or off is a one-line change here. Names must match
// categories.js exactly.
export const SOLAR_CATEGORY = 'Solar check-up & repair'

export const enabledCategories = Object.freeze(['Electrician', 'Plumber', 'AC technician', 'Cleaner', 'Painter'])

export function isCategoryEnabled(category) {
	return enabledCategories.includes(category)
}
