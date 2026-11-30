// DEMO DATA ONLY. Every technician and request below is fictional: invented
// names, no real phone numbers or emails, no ratings or reviews. Each listing
// carries isDemoAccount: true and is labelled "Demo listing" in the UI.
// Prices are illustrative placeholders, not validated pricing.
import { categoryGroupFor } from './categories.js'
import { CHECKUP_PRICE, SOLAR_CATEGORY } from './serviceConfig.js'

function makeService(category, id, name, description, pricingType, price, details = {}) {
  return { id, category, name, description, pricingType, price, details }
}

function makeProvider(id, name, category, area, availability, bio, services, serviceAreas = [area], experienceYears = 0) {
  const group = categoryGroupFor(category)
  return {
    id,
    name,
    fullName: name,
    trade: category,
    category,
    categories: [category],
    categoryGroup: group?.id || '',
    area,
    baseArea: area,
    state: 'Lagos',
    serviceAreas,
    availability,
    availableNow: ['Available today', 'Available this week'].includes(availability),
    bio,
    introduction: bio,
    services,
    rating: null,
    reviewCount: 0,
    reviews: [],
    work: [],
    experienceYears,
    experience: experienceYears ? `${experienceYears} years` : '',
    published: true,
    isDemoAccount: true,
  }
}

const solar = (id, name, description, pricingType, price, specialism) => makeService(SOLAR_CATEGORY, id, name, description, pricingType, price, specialism ? { specialism } : {})

// The standard check-up every technician offers, so customers compare like with like.
const healthCheck = (prefix) => solar(`${prefix}-check`, 'Solar health check', 'On-site check of panels, batteries, inverter and wiring safety, with a written report.', 'fixed', CHECKUP_PRICE)

export const demoProviders = [
  makeProvider('p-emeka', 'Emeka Nwosu', SOLAR_CATEGORY, 'Yaba', 'Available today', 'Hybrid inverter and lithium battery specialist. Most visits start with batteries that no longer last the night.', [
    healthCheck('emeka'),
    solar('emeka-battery', 'Battery fault diagnosis', 'Load test of each battery and a replacement or repair quote.', 'starting', 10000, 'lithium and tubular batteries'),
    solar('emeka-inverter', 'Inverter fault repair', 'Fault finding for inverters that beep, trip or refuse to switch over.', 'quote', null, 'hybrid inverters'),
  ], ['Yaba', 'Surulere', 'Ebute Metta', 'Akoka'], 9),
  makeProvider('p-funmi', 'Funmilayo Adeyemi', SOLAR_CATEGORY, 'Lekki Phase 1', 'Available this week', 'Rooftop panel installer turned maintenance technician. Checks mounting, cabling and why panels under-charge.', [
    healthCheck('funmi'),
    solar('funmi-panels', 'Panel cleaning and mounting check', 'Clean panels, tighten mounts and check for shading or cracked cells.', 'starting', 12000, 'rooftop panels'),
    solar('funmi-wiring', 'DC wiring and breaker safety check', 'Inspect cables, connectors, fuses and breakers between panels and inverter.', 'fixed', 18000),
  ], ['Lekki Phase 1', 'Victoria Island', 'Ikoyi', 'Ajah'], 7),
  makeProvider('p-ibrahim', 'Ibrahim Lawal', SOLAR_CATEGORY, 'Ikeja', 'Available this week', 'Electrical engineer focused on safe installations: earthing, surge protection and correctly sized cables.', [
    healthCheck('ibrahim'),
    solar('ibrahim-earthing', 'Earthing and surge protection check', 'Test earthing and surge protection, then quote for any fixes.', 'fixed', 20000, 'earthing and surge protection'),
    solar('ibrahim-upgrade', 'System upgrade advice', 'Assess whether more panels or batteries will actually help your usage.', 'quote', null),
  ], ['Ikeja', 'Ikeja GRA', 'Magodo', 'Ojodu', 'Maryland'], 12),
  makeProvider('p-chinedu', 'Chinedu Okeke', SOLAR_CATEGORY, 'Ajah', 'By appointment', 'Services small-business and estate systems along the Lekki–Epe corridor, including charge controllers.', [
    healthCheck('chinedu'),
    solar('chinedu-controller', 'Charge controller replacement', 'Replace a failed MPPT or PWM charge controller; part priced separately.', 'starting', 15000, 'charge controllers'),
  ], ['Ajah', 'Sangotedo', 'Lekki Phase 1', 'Abraham Adesanya'], 6),
  makeProvider('p-bisola', 'Bisola Ogunleye', SOLAR_CATEGORY, 'Surulere', 'Available today', 'Calm, thorough check-ups for homes with older inverter and battery setups. Explains findings in plain language.', [
    healthCheck('bisola'),
    solar('bisola-battery', 'Battery terminal cleaning and top-up', 'Clean corroded terminals and top up lead-acid batteries where safe.', 'fixed', 8000, 'lead-acid / tubular batteries'),
  ], ['Surulere', 'Yaba', 'Gbagada', 'Mushin'], 5),
]

const futureDate = (daysAhead) => {
  const date = new Date()
  date.setDate(date.getDate() + daysAhead)
  return date.toISOString().slice(0, 10)
}

// Fictional customers. Shown only in the demo provider workspace.
export const demoBookings = [
  { id: 'SH-DEMO-201', providerId: 'p-emeka', providerName: 'Emeka Nwosu', service: 'Solar health check', serviceCategory: SOLAR_CATEGORY, servicePrice: 15000, pricingType: 'fixed', date: futureDate(2), time: '10:00', customerName: 'Nneka Obi', phone: '08031234567', state: 'Lagos', area: 'Yaba', address: 'Alagomeji, Yaba', description: 'Batteries are flat by 1am even though they are only two years old.', answers: { issue: 'Batteries flat by 1am; two years old', systemType: 'Panels, inverter and batteries', inverterSize: '5kVA', batteryType: 'Lithium', safetyConcern: 'No', date: futureDate(2) }, status: 'pending', createdAt: new Date().toISOString(), demo: true },
  { id: 'SH-DEMO-202', providerId: 'p-funmi', providerName: 'Funmilayo Adeyemi', service: 'Panel cleaning and mounting check', serviceCategory: SOLAR_CATEGORY, servicePrice: 12000, pricingType: 'starting', date: futureDate(4), time: '09:00', customerName: 'Tomi Adebisi', phone: '08049876543', state: 'Lagos', area: 'Lekki Phase 1', address: 'Admiralty Way, Lekki Phase 1', description: 'Panels look dusty and charging seems weaker since the harmattan.', answers: { issue: 'Weaker charging since harmattan', systemType: 'Panels, inverter and batteries', safetyConcern: 'No', date: futureDate(4) }, status: 'pending', createdAt: new Date().toISOString(), demo: true },
  { id: 'SH-DEMO-203', providerId: 'p-ibrahim', providerName: 'Ibrahim Lawal', service: 'Solar health check', serviceCategory: SOLAR_CATEGORY, servicePrice: 15000, pricingType: 'fixed', date: futureDate(1), time: '14:00', customerName: 'Sola Martins', phone: '08061112233', state: 'Lagos', area: 'Ikeja GRA', address: 'Opebi Road, Ikeja', description: 'Burning smell near the inverter yesterday evening.', answers: { issue: 'Burning smell near inverter', systemType: 'Inverter and batteries only (no panels)', inverterSize: '3.5kVA', safetyConcern: 'Yes: burning smell, sparks, heat or exposed wires', date: futureDate(1) }, status: 'pending', createdAt: new Date().toISOString(), demo: true },
]
