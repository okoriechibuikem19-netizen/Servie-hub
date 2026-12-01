// DEMO DATA ONLY. Every artisan and request below is fictional: invented names,
// no real phone numbers or emails, no ratings or reviews. Each listing has
// isDemoAccount: true and is labelled "Demo listing" in the UI.
// Prices are indicative placeholders in naira, not validated market rates.
import { categoryGroupFor } from './categories.js'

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
    // Demo only: marks these fictional listings as having passed ID and guarantor checks.
    // Self-registered profiles never get this until a real verification process exists.
    idChecked: true,
    jobsCompleted: 0,
  }
}

const service = (category) => (id, name, description, pricingType, price, details) => makeService(category, id, name, description, pricingType, price, details)
const electrician = service('Electrician')
const plumber = service('Plumber')
const ac = service('AC technician')
const cleaner = service('Cleaner')
const painter = service('Painter')

export const demoProviders = [
  // Electricians
  makeProvider('p-emeka', 'Emeka Nwosu', 'Electrician', 'Yaba', 'Available today', 'House wiring, sockets and tripping breakers. Explains the fault before touching anything.', [
    electrician('emeka-fault', 'Fault finding visit', 'Trace a tripping breaker, dead socket or flickering lights.', 'fixed', 8000, { specialism: 'fault finding, sockets' }),
    electrician('emeka-socket', 'Socket or switch replacement', 'Replace a faulty socket or switch; part priced separately.', 'starting', 5000),
    electrician('emeka-rewire', 'House rewiring', 'Full or partial rewiring after an inspection.', 'quote', null),
  ], ['Yaba', 'Akoka', 'Surulere', 'Ebute Metta'], 9),
  makeProvider('p-ibrahim', 'Ibrahim Lawal', 'Electrician', 'Ikeja', 'Available this week', 'Changeover switches, distribution boards and safe earthing for homes and small shops.', [
    electrician('ibrahim-fault', 'Fault finding visit', 'Find out why power keeps tripping or a room has no light.', 'fixed', 10000, { specialism: 'changeover switches, earthing' }),
    electrician('ibrahim-changeover', 'Changeover switch installation', 'Install a changeover for generator and NEPA supply.', 'starting', 15000),
    electrician('ibrahim-lights', 'Light fitting installation', 'Fix ceiling or wall lights; fittings supplied by you.', 'starting', 6000),
  ], ['Ikeja', 'Ikeja GRA', 'Ojodu', 'Maryland'], 12),
  makeProvider('p-tunde', 'Tunde Bakare', 'Electrician', 'Lekki Phase 1', 'By appointment', 'Estate and apartment electrical work along the Lekki axis, including new fittings.', [
    electrician('tunde-fault', 'Fault finding visit', 'Diagnose electrical faults in flats and duplexes.', 'fixed', 12000),
    electrician('tunde-fittings', 'New fittings and points', 'Add sockets, lights or an AC point.', 'quote', null),
  ], ['Lekki Phase 1', 'Victoria Island', 'Ajah'], 7),

  // Plumbers
  makeProvider('p-segun', 'Segun Adeyemi', 'Plumber', 'Surulere', 'Available today', 'Leaks, blocked drains and bathroom fittings. Brings basic parts on the first visit.', [
    plumber('segun-leak', 'Leak repair', 'Find and fix a leaking pipe, tap or tank connection.', 'starting', 7000),
    plumber('segun-fittings', 'Toilet or tap replacement', 'Replace a toilet cistern, tap or shower mixer; part priced separately.', 'starting', 10000),
  ], ['Surulere', 'Yaba', 'Mushin'], 11),
  makeProvider('p-musa', 'Musa Abubakar', 'Plumber', 'Ikeja', 'Available this week', 'Water pumps, overhead tanks and low pressure problems for homes and offices.', [
    plumber('musa-pump', 'Water pump repair', 'Check and repair a pumping machine that will not lift water.', 'quote', null),
    plumber('musa-pressure', 'Low water pressure check', 'Find blockages or leaks causing weak flow.', 'fixed', 9000),
  ], ['Ikeja', 'Ogba', 'Agege', 'Maryland'], 8),
  makeProvider('p-chinedu', 'Chinedu Okeke', 'Plumber', 'Ajah', 'By appointment', 'New bathroom and kitchen plumbing in estates around Ajah and Sangotedo.', [
    plumber('chinedu-bath', 'Bathroom plumbing installation', 'Pipework for a new or renovated bathroom.', 'quote', null),
    plumber('chinedu-leak', 'Leak repair', 'Fix leaks under sinks and behind tiles.', 'starting', 8000),
  ], ['Ajah', 'Sangotedo', 'Abraham Adesanya'], 6),

  // AC technicians
  makeProvider('p-kelechi', 'Kelechi Eze', 'AC technician', 'Ikeja GRA', 'Available today', 'Split and window units: servicing, gas refills and units that blow warm air.', [
    ac('kelechi-service', 'AC servicing (split unit)', 'Clean filters, coils and drain line; check the gas level.', 'starting', 12000),
    ac('kelechi-gas', 'Gas refill', 'Find the leak first, then refill; gas priced by type.', 'starting', 18000),
  ], ['Ikeja GRA', 'Ikeja', 'Magodo', 'Ojodu'], 10),
  makeProvider('p-dapo', 'Dapo Olaniyan', 'AC technician', 'Victoria Island', 'Available this week', 'Office and apartment air conditioning on the Island, including new installations.', [
    ac('dapo-service', 'AC servicing (split unit)', 'Full service for one indoor and outdoor unit.', 'starting', 15000),
    ac('dapo-install', 'AC installation', 'Mount a new split unit, including piping and drainage.', 'quote', null),
  ], ['Victoria Island', 'Ikoyi', 'Lekki Phase 1'], 9),

  // Cleaners
  makeProvider('p-funke', 'Funke Akinola', 'Cleaner', 'Ikeja', 'Available this week', 'Deep cleans for move-ins, move-outs and after renovations. Brings her own supplies.', [
    cleaner('funke-deep', 'One-bedroom deep clean', 'Kitchen, bathroom, floors and windows, inside only.', 'starting', 20000),
    cleaner('funke-post', 'Post-construction clean', 'Remove dust, paint spots and debris after building work.', 'quote', null),
  ], ['Ikeja', 'Maryland', 'Gbagada'], 6),
  makeProvider('p-blessing', 'Blessing Okon', 'Cleaner', 'Akoka', 'Available today', 'Regular home cleaning for busy families and students around Yaba and Akoka.', [
    cleaner('blessing-weekly', 'Regular home clean', 'Weekly or fortnightly clean of a flat up to three bedrooms.', 'starting', 15000),
    cleaner('blessing-deep', 'Deep clean', 'Thorough clean including cupboards and appliances.', 'starting', 25000),
  ], ['Akoka', 'Yaba', 'Bariga'], 4),

  // Painters
  makeProvider('p-bisola', 'Bisola Ogunleye', 'Painter', 'Surulere', 'Available this week', 'Interior painting with careful preparation: patching, sanding and clean edges.', [
    painter('bisola-room', 'Room painting (labour)', 'Paint walls and ceiling of one room; paint bought separately.', 'starting', 35000, { specialism: 'interiors' }),
    painter('bisola-touchup', 'Touch-up and patching', 'Fill cracks and repaint marked areas.', 'starting', 15000),
  ], ['Surulere', 'Yaba', 'Ebute Metta'], 8),
  makeProvider('p-yusuf', 'Yusuf Bello', 'Painter', 'Gbagada', 'By appointment', 'Exterior and fence painting, including weather-resistant finishes for the rainy season.', [
    painter('yusuf-exterior', 'Exterior painting', 'Walls and fence of a bungalow or duplex, after inspection.', 'quote', null, { specialism: 'exteriors' }),
    painter('yusuf-room', 'Room painting (labour)', 'Interior walls of one room.', 'starting', 30000),
  ], ['Gbagada', 'Ikeja', 'Ogudu'], 13),
]

const futureDate = (daysAhead) => {
  const date = new Date()
  date.setDate(date.getDate() + daysAhead)
  return date.toISOString().slice(0, 10)
}

// Fictional customers. Shown only in the demo artisan workspace.
export const demoBookings = [
  { id: 'SH-DEMO-301', providerId: 'p-emeka', providerName: 'Emeka Nwosu', service: 'Fault finding visit', serviceCategory: 'Electrician', servicePrice: 8000, pricingType: 'fixed', date: futureDate(2), time: '10:00', customerName: 'Nneka Obi', phone: '08031234567', state: 'Lagos', area: 'Yaba', address: 'Alagomeji, Yaba', description: 'Two kitchen sockets stopped working after a power surge.', answers: { attention: 'Two kitchen sockets stopped working after a power surge', urgent: 'No', date: futureDate(2) }, status: 'pending', createdAt: new Date().toISOString(), demo: true },
  { id: 'SH-DEMO-302', providerId: 'p-segun', providerName: 'Segun Adeyemi', service: 'Leak repair', serviceCategory: 'Plumber', servicePrice: 7000, pricingType: 'starting', date: futureDate(3), time: '09:00', customerName: 'Tomi Adebisi', phone: '08049876543', state: 'Lagos', area: 'Surulere', address: 'Bode Thomas Street, Surulere', description: 'Water dripping under the kitchen sink.', answers: { requestDetails: 'Water dripping under the kitchen sink', date: futureDate(3) }, status: 'pending', createdAt: new Date().toISOString(), demo: true },
  { id: 'SH-DEMO-303', providerId: 'p-kelechi', providerName: 'Kelechi Eze', service: 'AC servicing (split unit)', serviceCategory: 'AC technician', servicePrice: 12000, pricingType: 'starting', date: futureDate(1), time: '14:00', customerName: 'Sola Martins', phone: '08061112233', state: 'Lagos', area: 'Ikeja GRA', address: 'Isaac John Street, Ikeja GRA', description: 'Bedroom split AC is blowing warm air.', answers: { requestDetails: 'Bedroom split AC is blowing warm air', date: futureDate(1) }, status: 'pending', createdAt: new Date().toISOString(), demo: true },
]
