import { categoryGroupFor } from './categories.js'

function makeService(category, id, name, description, pricingType, price, details = {}) {
  return { id, category, name, description, pricingType, price, details }
}

function makeProvider(id, name, category, area, availability, bio, services, serviceAreas = [area]) {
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
    experienceYears: 0,
    published: true,
    isDemoAccount: true,
  }
}

export const demoProviders = [
  makeProvider('p-adebayo', 'Adebayo Okafor', 'Plumber', 'Yaba', 'Available today', 'Residential plumbing for fittings, leaks and water-flow concerns. Share a few details to discuss the scope before work begins.', [
    makeService('Plumber', 'adebayo-taps', 'Tap repair', 'Inspect and repair a leaking or stiff tap.', 'starting', 12000),
    makeService('Plumber', 'adebayo-leak', 'Pipe leak diagnosis', 'Trace a visible household pipe leak and discuss repair options.', 'quote', null),
    makeService('Plumber', 'adebayo-fixtures', 'Bathroom fixture installation', 'Install an agreed bathroom fixture; parts discussed separately.', 'starting', 28000),
  ], ['Yaba', 'Surulere']),
  makeProvider('p-chioma', 'Chioma Eze', 'Electrician', 'Lekki Phase 1', 'Available this week', 'Residential electrical installation and fault-finding, with clear safety questions before a visit.', [
    makeService('Electrician', 'chioma-fault', 'Electrical fault diagnosis', 'Inspect a reported electrical fault and discuss safe next steps.', 'starting', 15000, { specialism: 'Fault finding and safety checks' }),
    makeService('Electrician', 'chioma-light', 'Light fitting installation', 'Install agreed interior light fittings.', 'fixed', 18000, { specialism: 'Lighting' }),
    makeService('Electrician', 'chioma-socket', 'Socket replacement', 'Replace a compatible household socket after inspection.', 'starting', 14000, { specialism: 'Sockets and switches' }),
  ], ['Lekki Phase 1', 'Victoria Island', 'Ikoyi']),
  makeProvider('p-olumide', 'Olumide Bakare', 'Carpenter', 'Surulere', 'Available this week', 'Made-to-measure shelving, furniture adjustments and carpentry estimates for homes and small workspaces.', [
    makeService('Carpenter', 'olumide-door', 'Door adjustment', 'Assess and adjust an interior door that sticks or does not close smoothly.', 'starting', 20000),
    makeService('Carpenter', 'olumide-shelf', 'Shelf installation', 'Measure and install an agreed wall shelf; materials are separate.', 'quote', null),
  ]),
  makeProvider('p-funke', 'Funke Akinola', 'Cleaner', 'Ikeja GRA', 'Available today', 'Routine and deep-cleaning visits with a room checklist agreed before the service.', [
    makeService('Cleaner', 'funke-bedroom', 'One-bedroom deep clean', 'Deep clean of an agreed one-bedroom home.', 'starting', 18000),
    makeService('Cleaner', 'funke-move', 'Move-in clean', 'Prepare an empty home for move-in; scope depends on size and condition.', 'quote', null),
  ], ['Ikeja GRA', 'Ikeja', 'Magodo']),
  makeProvider('p-emeka', 'Emeka Nwosu', 'AC technician', 'Ikeja', 'Available this week', 'Household appliance troubleshooting. Parts and any additional repair work are agreed separately.', [
    makeService('AC technician', 'emeka-fridge', 'Refrigerator diagnosis', 'Inspect temperature or cooling concerns and discuss next steps.', 'starting', 18000),
    makeService('AC technician', 'emeka-washer', 'Washing machine diagnosis', 'Check common washing-machine faults.', 'starting', 16000),
  ]),
  makeProvider('p-mariam', 'Mariam Bello', 'Painter', 'Victoria Island', 'Available this week', 'Interior painting estimates with surface preparation and the work area agreed in advance.', [
    makeService('Painter', 'mariam-room', 'Room repaint', 'Labour estimate for repainting one room; paint and surface condition affect the final quote.', 'starting', 25000),
    makeService('Painter', 'mariam-wall', 'Feature wall', 'Discuss colour, wall dimensions and preparation before confirming a quote.', 'quote', null),
  ], ['Victoria Island', 'Ikoyi', 'Lekki Phase 1']),
  makeProvider('p-seun', 'Seun Adeyemi', 'Plumber', 'Ikoyi', 'Available today', 'Water-system checks and bathroom installation estimates for homes in Ikoyi and nearby areas.', [
    makeService('Plumber', 'seun-leak', 'Leak inspection', 'Inspect an accessible water leak and outline repair options.', 'starting', 22000),
    makeService('Plumber', 'seun-toilet', 'Toilet installation', 'Install a customer-selected toilet; materials quoted separately.', 'quote', null),
  ]),
  makeProvider('p-grace', 'Grace Ojo', 'Electrician', 'Magodo', 'Weekdays', 'Electrical maintenance and light or fan installation, with a service scope agreed before the visit.', [
    makeService('Electrician', 'grace-socket', 'Socket inspection', 'Check a socket or switch and explain safe repair options.', 'starting', 13000),
    makeService('Electrician', 'grace-fan', 'Ceiling fan installation', 'Install one compatible ceiling fan.', 'fixed', 24000),
  ]),
  makeProvider('p-kunle', 'Kunle Ogunleye', 'Carpenter', 'Ajah', 'Available this week', 'Furniture repairs and made-to-measure storage for apartments and family homes.', [
    makeService('Carpenter', 'kunle-cabinet', 'Cabinet hinge repair', 'Inspect and adjust loose cupboard hinges.', 'starting', 17000),
    makeService('Carpenter', 'kunle-wardrobe', 'Wardrobe adjustment', 'Discuss fit, hardware and repair scope.', 'quote', null),
  ], ['Ajah', 'Lekki Phase 1']),
  makeProvider('p-zainab', 'Zainab Yusuf', 'Cleaner', 'Lekki Phase 1', 'Available today', 'Routine and deep-cleaning visits tailored to the size and needs of each home.', [
    makeService('Cleaner', 'zainab-studio', 'Studio deep clean', 'Deep clean of an agreed studio apartment.', 'fixed', 15000),
    makeService('Cleaner', 'zainab-kitchen', 'Kitchen deep clean', 'Focused clean of an agreed kitchen area.', 'starting', 14000),
  ]),
  makeProvider('p-ifeanyi', 'Ifeanyi Nnamdi', 'AC technician', 'Yaba', 'Weekends', 'Practical appliance troubleshooting for common kitchen and laundry equipment.', [
    makeService('AC technician', 'ifeanyi-micro', 'Microwave diagnosis', 'Inspect common microwave faults before any repair is agreed.', 'starting', 12000),
    makeService('AC technician', 'ifeanyi-cooker', 'Cooker check', 'Check cooker ignition and operation.', 'quote', null),
  ]),
  makeProvider('p-rahmat', 'Rahmat Danjuma', 'Painter', 'Surulere', 'Available this week', 'Interior and exterior painting estimates with preparation and scope discussed up front.', [
    makeService('Painter', 'rahmat-room', 'Room repaint estimate', 'Estimate labour for a room repaint after discussing dimensions and condition.', 'starting', 20000),
    makeService('Painter', 'rahmat-gate', 'Gate repaint', 'Discuss preparation and materials before confirming a price.', 'quote', null),
  ]),
  makeProvider('p-tomi', 'Tomi Adebayo', 'Maths tutor', 'Yaba', 'Weekdays', 'Patient maths tutoring for secondary-school learners, with sessions planned around each student’s goals.', [
    makeService('Maths tutor', 'tomi-junior', 'Junior secondary maths lesson', 'One-to-one lesson; subject, level and format agreed with the family.', 'fixed', 10000, { subjects: 'Fractions, algebra, geometry and school support' }),
    makeService('Maths tutor', 'tomi-exam', 'Exam preparation', 'Focused lesson plan for a named exam or maths topic.', 'starting', 12000, { subjects: 'BECE and foundational exam preparation' }),
  ], ['Yaba', 'Surulere', 'Online']),
  makeProvider('p-ngozi', 'Ngozi Ekwueme', 'English tutor', 'Ikeja', 'Available this week', 'English-language support for reading, writing and exam preparation, online or in person.', [
    makeService('English tutor', 'ngozi-writing', 'Writing and reading lesson', 'One-to-one session for a learner’s current level and goals.', 'starting', 11000, { subjects: 'Reading comprehension and writing' }),
    makeService('English tutor', 'ngozi-ielts', 'IELTS preparation', 'Discuss target score, schedule and lesson format.', 'quote', null, { subjects: 'IELTS preparation' }),
  ], ['Ikeja', 'Magodo', 'Online']),
  makeProvider('p-kosi', 'Kosi Nwankwo', 'Caterer', 'Surulere', 'By appointment', 'Catering enquiries for family gatherings and events. Menus, guest count and service style shape the quote.', [
    makeService('Caterer', 'kosi-party', 'Small event catering', 'Menu planning and food preparation for a gathering; final price follows guest count and menu.', 'quote', null, { guestCapacity: 180, cuisine: 'Nigerian and continental menus' }),
    makeService('Caterer', 'kosi-small-chops', 'Small chops platter', 'Platter options with quantities and delivery scope confirmed per request.', 'starting', 35000, { guestCapacity: 80, cuisine: 'Small chops and party snacks' }),
  ], ['Surulere', 'Yaba', 'Ikeja']),
  makeProvider('p-chika', 'Chika Nwosu', 'Baker', 'Yaba', 'Weekends', 'Custom cakes and baked treats for birthdays and small celebrations; design and delivery are agreed before pricing.', [
    makeService('Baker', 'chika-cake', 'Celebration cake', 'Share servings, design references and date for a tailored quote.', 'quote', null, { specialism: 'Celebration cakes and cupcakes' }),
    makeService('Baker', 'chika-pastry', 'Pastry box', 'Assorted pastry box with quantity and pickup details agreed.', 'starting', 18000, { specialism: 'Pastries and snack boxes' }),
  ]),
  makeProvider('p-ifeoma', 'Ifeoma Okeke', 'Event decorator', 'Lekki Phase 1', 'Available this week', 'Event styling consultations for birthdays, intimate weddings and family occasions.', [
    makeService('Event decorator', 'ifeoma-styling', 'Event styling consultation', 'Discuss event theme, venue, date and setup requirements.', 'fixed', 20000),
    makeService('Event decorator', 'ifeoma-setup', 'Event decor setup', 'A tailored quote based on venue, guest count and decor scope.', 'quote', null),
  ], ['Lekki Phase 1', 'Victoria Island', 'Ajah']),
  makeProvider('p-sade', 'Sade Balogun', 'Photographer', 'Victoria Island', 'By appointment', 'Portrait and event photography enquiries with deliverables and timing agreed per request.', [
    makeService('Photographer', 'sade-portrait', 'Portrait session', 'Discuss location, number of people and image deliverables.', 'starting', 45000),
    makeService('Photographer', 'sade-event', 'Event photography', 'A quote based on event duration, location and deliverables.', 'quote', null),
  ], ['Victoria Island', 'Ikoyi', 'Lekki Phase 1']),
  makeProvider('p-amaka', 'Amaka Umeh', 'Makeup artist', 'Ikeja GRA', 'Weekends', 'Makeup bookings for celebrations and personal occasions. Share timing and preferred look for a quote.', [
    makeService('Makeup artist', 'amaka-soft-glam', 'Soft glam makeup', 'One-person makeup booking; travel and timing are agreed separately.', 'starting', 30000),
    makeService('Makeup artist', 'amaka-bridal', 'Bridal makeup enquiry', 'A tailored quote based on date, location and number of people.', 'quote', null),
  ], ['Ikeja GRA', 'Ikeja', 'Magodo']),
  makeProvider('p-halima', 'Halima Yusuf', 'Hairstylist', 'Yaba', 'Available this week', 'Hair styling and appointment enquiries for everyday wear and events.', [
    makeService('Hairstylist', 'halima-braids', 'Braiding appointment', 'Share preferred style, length and any material needs.', 'starting', 25000),
    makeService('Hairstylist', 'halima-event', 'Event styling', 'A quote based on style, date and location.', 'quote', null),
  ], ['Yaba', 'Surulere', 'Online']),
  makeProvider('p-babatunde', 'Babatunde Aina', 'Barber', 'Surulere', 'Available today', 'Men’s grooming appointments with service details agreed before the visit.', [
    makeService('Barber', 'babatunde-cut', 'Haircut', 'One-person haircut appointment.', 'fixed', 8000),
    makeService('Barber', 'babatunde-home', 'At-home grooming', 'Travel fee and preferred time confirmed in the request.', 'starting', 15000),
  ]),
]

const futureDate = (daysAhead) => {
  const date = new Date()
  date.setDate(date.getDate() + daysAhead)
  return date.toISOString().slice(0, 10)
}

export const demoBookings = [
  { id: 'SH-DEMO-101', providerId: 'p-adebayo', providerName: 'Adebayo Okafor', service: 'Pipe leak diagnosis', servicePrice: null, pricingType: 'quote', date: futureDate(2), time: '09:00', customerName: 'Nneka Obi', phone: '08031234567', area: 'Yaba', address: 'Alagomeji, Yaba', description: 'There is a slow leak below the kitchen sink.', answers: { attention: 'Slow leak under kitchen sink', urgent: 'No' }, status: 'pending', createdAt: new Date().toISOString(), demo: true },
  { id: 'SH-DEMO-102', providerId: 'p-chioma', providerName: 'Chioma Eze', service: 'Light fitting installation', servicePrice: 18000, pricingType: 'fixed', date: futureDate(3), time: '11:00', customerName: 'Tomi Adebisi', phone: '08049876543', area: 'Lekki Phase 1', address: 'Admiralty Way, Lekki Phase 1', description: 'Install two ceiling lights in the sitting room.', answers: { attention: 'Two new ceiling lights', urgent: 'No' }, status: 'available', createdAt: new Date().toISOString(), demo: true },
  { id: 'SH-DEMO-103', providerId: 'p-funke', providerName: 'Funke Akinola', service: 'One-bedroom deep clean', servicePrice: 18000, pricingType: 'starting', date: futureDate(4), time: '08:00', customerName: 'Sola Martins', phone: '08061112233', area: 'Ikeja GRA', address: 'Opebi Road, Ikeja', description: 'Deep clean before a move-in; include kitchen and bathroom.', answers: {}, status: 'pending', createdAt: new Date().toISOString(), demo: true },
  { id: 'SH-DEMO-104', providerId: 'p-tomi', providerName: 'Tomi Adebayo', service: 'Junior secondary maths lesson', servicePrice: 10000, pricingType: 'fixed', date: futureDate(2), time: '16:00', customerName: 'Bisi A.', phone: '08012344321', area: 'Yaba', address: 'Online', description: 'Looking for weekly help with algebra.', answers: { subject: 'Algebra', studentLevel: 'Junior secondary', lessonFormat: 'Online', preferredSchedule: 'Weekdays after 4pm' }, status: 'pending', createdAt: new Date().toISOString(), demo: true },
  { id: 'SH-DEMO-105', providerId: 'p-kosi', providerName: 'Kosi Nwankwo', service: 'Small event catering', servicePrice: null, pricingType: 'quote', date: futureDate(8), time: '12:00', customerName: 'Ada O.', phone: '08078901234', area: 'Surulere', address: 'Adeniran Ogunsanya, Surulere', description: 'Food for a family celebration.', answers: { eventDate: futureDate(8), guestCount: 60, eventType: 'Family gathering', menuNotes: 'Nigerian dishes; two vegetarian guests' }, status: 'pending', createdAt: new Date().toISOString(), demo: true },
]
