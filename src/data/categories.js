import { isCategoryEnabled, SOLAR_CATEGORY } from './serviceConfig.js'

// Every group and category the product knows about, enabled or not.
// Use `serviceGroups` / `categories` below for anything customers see.
export const allServiceGroups = [
	{
		id: 'home-repairs',
		label: 'Home & Repairs',
		description: 'Help with everyday fixes and home projects.',
		accent: 'teal',
		categories: ['Electrician', 'Plumber', 'Cleaner', 'Carpenter', 'AC technician', 'Painter'],
	},
	{
		id: 'learning',
		label: 'Learning',
		description: 'One-to-one support for students and lifelong learners.',
		accent: 'blue',
		categories: ['Maths tutor', 'English tutor', 'Coding tutor'],
	},
	{
		id: 'food-events',
		label: 'Food & Events',
		description: 'Make gatherings easier, from the menu to the finishing touches.',
		accent: 'orange',
		categories: ['Caterer', 'Baker', 'Event decorator', 'Photographer'],
	},
	{
		id: 'personal-care',
		label: 'Beauty & Personal Care',
		description: 'Find personal-care providers for a day out or a special occasion.',
		accent: 'coral',
		categories: ['Makeup artist', 'Hairstylist', 'Barber'],
	},
	{
		id: 'solar',
		label: 'Solar & Power',
		description: 'Health checks and repairs for home and small-business solar systems.',
		accent: 'teal',
		categories: [SOLAR_CATEGORY],
	},
]

// Only the groups/categories switched on in serviceConfig.js. A group with no
// enabled categories disappears entirely.
export const serviceGroups = allServiceGroups
	.map((group) => ({ ...group, categories: group.categories.filter(isCategoryEnabled) }))
	.filter((group) => group.categories.length > 0)
export const categories = serviceGroups.flatMap((group) => group.categories)
export const areas = ['Yaba', 'Lekki Phase 1', 'Surulere', 'Ikeja GRA', 'Ikeja', 'Victoria Island', 'Ikoyi', 'Magodo', 'Ajah']

// Looks across ALL groups so older records in a disabled category still resolve.
export function categoryGroupFor(category) {
	return allServiceGroups.find((group) => group.categories.includes(category)) ?? null
}

export const requestFieldSchemas = {
	[SOLAR_CATEGORY]: [
		{ key: 'issue', label: 'What is happening with your system?', type: 'textarea', required: true, placeholder: 'e.g. Batteries drain by midnight, inverter beeps, panels not charging, or just a routine check.' },
		{ key: 'systemType', label: 'What do you have?', type: 'select', required: true, options: ['Panels, inverter and batteries', 'Inverter and batteries only (no panels)', 'Not sure'] },
		{ key: 'inverterSize', label: 'Inverter size, if known', type: 'text', required: false, placeholder: 'e.g. 3.5kVA, 5kVA' },
		{ key: 'batteryType', label: 'Battery type, if known', type: 'select', required: false, options: ['Lithium', 'Lead-acid / tubular', 'Not sure'] },
		{ key: 'safetyConcern', label: 'Any signs of danger?', type: 'select', required: true, options: ['No', 'Yes: burning smell, sparks, heat or exposed wires'] },
		{ key: 'date', label: 'Preferred visit date', type: 'date', required: true },
	],
	Electrician: [
		{ key: 'attention', label: 'What needs attention?', type: 'textarea', required: true, placeholder: 'Describe the electrical issue or installation.' },
		{ key: 'urgent', label: 'Is this an urgent fault?', type: 'select', required: true, options: ['No', 'Yes, there is an immediate safety concern'] },
		{ key: 'date', label: 'Preferred visit date', type: 'date', required: true },
	],
	'Maths tutor': [
		{ key: 'subject', label: 'Subject or maths topic', type: 'text', required: true, placeholder: 'e.g. Algebra, WAEC revision' },
		{ key: 'studentLevel', label: 'Student level', type: 'select', required: true, options: ['Primary', 'Junior secondary', 'Senior secondary', 'University', 'Adult learner'] },
		{ key: 'lessonFormat', label: 'Online or in-person', type: 'select', required: true, options: ['Online', 'In-person'] },
		{ key: 'preferredSchedule', label: 'Preferred schedule', type: 'text', required: true, placeholder: 'e.g. Saturdays after 10am' },
	],
	'English tutor': [
		{ key: 'subject', label: 'English focus', type: 'text', required: true, placeholder: 'e.g. Reading, writing, IELTS' },
		{ key: 'studentLevel', label: 'Student level', type: 'select', required: true, options: ['Primary', 'Junior secondary', 'Senior secondary', 'University', 'Adult learner'] },
		{ key: 'lessonFormat', label: 'Online or in-person', type: 'select', required: true, options: ['Online', 'In-person'] },
		{ key: 'preferredSchedule', label: 'Preferred schedule', type: 'text', required: true, placeholder: 'e.g. Tuesdays and Thursdays after school' },
	],
	'Coding tutor': [
		{ key: 'subject', label: 'Language or coding topic', type: 'text', required: true, placeholder: 'e.g. Python basics, web development' },
		{ key: 'studentLevel', label: 'Student level', type: 'select', required: true, options: ['Beginner', 'Intermediate', 'Advanced', 'Child learner'] },
		{ key: 'lessonFormat', label: 'Online or in-person', type: 'select', required: true, options: ['Online', 'In-person'] },
		{ key: 'preferredSchedule', label: 'Preferred schedule', type: 'text', required: true, placeholder: 'e.g. Weekend afternoons' },
	],
	Caterer: [
		{ key: 'eventDate', label: 'Event date', type: 'date', required: true },
		{ key: 'guestCount', label: 'Estimated number of guests', type: 'number', required: true, min: 1, placeholder: 'e.g. 60' },
		{ key: 'eventType', label: 'Type of event', type: 'select', required: true, options: ['Birthday', 'Wedding', 'Naming ceremony', 'Corporate event', 'Family gathering', 'Other'] },
		{ key: 'menuNotes', label: 'Menu or dietary notes', type: 'textarea', required: false, placeholder: 'Share cuisine preferences, dietary needs or serving style.' },
	],
	default: [
		{ key: 'requestDetails', label: 'What would you like help with?', type: 'textarea', required: true, placeholder: 'Describe what you need and any useful details.' },
		{ key: 'date', label: 'Preferred date', type: 'date', required: false },
	],
}

export const serviceDetailSchemas = {
	[SOLAR_CATEGORY]: [{ key: 'specialism', label: 'Systems you work on', type: 'text', placeholder: 'e.g. lithium batteries, hybrid inverters, rooftop panels' }],
	Electrician: [{ key: 'specialism', label: 'Specialism', type: 'text', placeholder: 'e.g. lighting, wiring, solar' }],
	Plumber: [{ key: 'specialism', label: 'Specialism', type: 'text', placeholder: 'e.g. pipework, fittings, water tanks' }],
	'Maths tutor': [{ key: 'subjects', label: 'Topics taught', type: 'text', placeholder: 'e.g. algebra, geometry, exam prep' }],
	'English tutor': [{ key: 'subjects', label: 'Topics taught', type: 'text', placeholder: 'e.g. writing, reading, IELTS' }],
	'Coding tutor': [{ key: 'subjects', label: 'Languages / topics taught', type: 'text', placeholder: 'e.g. Python, HTML and CSS' }],
	Caterer: [{ key: 'guestCapacity', label: 'Typical guest capacity', type: 'number', min: 1, placeholder: 'e.g. 150' }, { key: 'cuisine', label: 'Cuisine / menu styles', type: 'text', placeholder: 'e.g. Nigerian, continental, small chops' }],
	Baker: [{ key: 'specialism', label: 'Specialism', type: 'text', placeholder: 'e.g. celebration cakes, pastries' }],
	Photographer: [{ key: 'specialism', label: 'Photography focus', type: 'text', placeholder: 'e.g. portraits, events, products' }],
}

export function getRequestFields(category) {
	return requestFieldSchemas[category] || requestFieldSchemas.default
}

export function getServiceDetails(category) {
	return serviceDetailSchemas[category] || []
}
