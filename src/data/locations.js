export const states = ['Abia', 'Adamawa', 'Akwa Ibom', 'Anambra', 'Bauchi', 'Bayelsa', 'Benue', 'Borno', 'Cross River', 'Delta', 'Ebonyi', 'Edo', 'Ekiti', 'Enugu', 'FCT', 'Gombe', 'Imo', 'Jigawa', 'Kaduna', 'Kano', 'Katsina', 'Kebbi', 'Kogi', 'Kwara', 'Lagos', 'Nasarawa', 'Niger', 'Ogun', 'Ondo', 'Osun', 'Oyo', 'Plateau', 'Rivers', 'Sokoto', 'Taraba', 'Yobe', 'Zamfara']
const key = 'service-hub-search-location-v1'
export function readLocation() {
  try { const value = JSON.parse(localStorage.getItem(key) || '{}'); return { state: states.includes(value.state) ? value.state : '', area: typeof value.area === 'string' ? value.area : '' } } catch { return { state: '', area: '' } }
}
export function saveLocation(value) { try { localStorage.setItem(key, JSON.stringify(value)) } catch { /* Search works without storage. */ } }

// ---- "Use my location": nearest Lagos area -----------------------------------------------
// Approximate centre of each area (good to roughly 1–2 km), used only to suggest the
// nearest area name. The coordinates the browser gives us never leave the page: they
// are not saved, not put in the URL and not sent to the server.
export const lagosAreas = [
  { area: 'Yaba', lat: 6.5095, lng: 3.3711 },
  { area: 'Akoka', lat: 6.5240, lng: 3.3880 },
  { area: 'Ebute Metta', lat: 6.4836, lng: 3.3800 },
  { area: 'Surulere', lat: 6.4969, lng: 3.3536 },
  { area: 'Mushin', lat: 6.5270, lng: 3.3500 },
  { area: 'Somolu', lat: 6.5400, lng: 3.3830 },
  { area: 'Bariga', lat: 6.5400, lng: 3.3970 },
  { area: 'Gbagada', lat: 6.5550, lng: 3.3890 },
  { area: 'Ilupeju', lat: 6.5530, lng: 3.3570 },
  { area: 'Anthony', lat: 6.5600, lng: 3.3700 },
  { area: 'Maryland', lat: 6.5711, lng: 3.3672 },
  { area: 'Ogudu', lat: 6.5770, lng: 3.3940 },
  { area: 'Ojota', lat: 6.5866, lng: 3.3797 },
  { area: 'Ketu', lat: 6.5950, lng: 3.3900 },
  { area: 'Magodo', lat: 6.6170, lng: 3.3830 },
  { area: 'Ojodu', lat: 6.6370, lng: 3.3640 },
  { area: 'Berger', lat: 6.6400, lng: 3.3700 },
  { area: 'Ikeja', lat: 6.6018, lng: 3.3515 },
  { area: 'Ikeja GRA', lat: 6.5800, lng: 3.3500 },
  { area: 'Ogba', lat: 6.6280, lng: 3.3420 },
  { area: 'Agege', lat: 6.6180, lng: 3.3210 },
  { area: 'Ifako-Ijaiye', lat: 6.6450, lng: 3.3200 },
  { area: 'Oshodi', lat: 6.5550, lng: 3.3430 },
  { area: 'Isolo', lat: 6.5370, lng: 3.3220 },
  { area: 'Ikotun', lat: 6.5480, lng: 3.2650 },
  { area: 'Egbeda', lat: 6.5920, lng: 3.2900 },
  { area: 'Idimu', lat: 6.5800, lng: 3.2560 },
  { area: 'Ipaja', lat: 6.6150, lng: 3.2650 },
  { area: 'Lagos Island', lat: 6.4541, lng: 3.3947 },
  { area: 'Ikoyi', lat: 6.4520, lng: 3.4350 },
  { area: 'Victoria Island', lat: 6.4281, lng: 3.4219 },
  { area: 'Lekki Phase 1', lat: 6.4474, lng: 3.4720 },
  { area: 'Lekki', lat: 6.4400, lng: 3.5300 },
  { area: 'Ajah', lat: 6.4689, lng: 3.5745 },
  { area: 'Sangotedo', lat: 6.4700, lng: 3.6300 },
  { area: 'Apapa', lat: 6.4489, lng: 3.3590 },
  { area: 'Festac Town', lat: 6.4667, lng: 3.2833 },
  { area: 'Amuwo Odofin', lat: 6.4600, lng: 3.3000 },
  { area: 'Ojo', lat: 6.4600, lng: 3.1800 },
  { area: 'Ikorodu', lat: 6.6194, lng: 3.5105 },
  { area: 'Epe', lat: 6.5840, lng: 3.9830 },
  { area: 'Badagry', lat: 6.4150, lng: 2.8813 },
]

/** Further than this from every area centre counts as "outside Lagos". */
export const LAGOS_MATCH_LIMIT_KM = 25

/** Great-circle distance in kilometres (haversine). */
export function distanceKm(a, b) {
  const rad = (degrees) => (degrees * Math.PI) / 180
  const dLat = rad(b.lat - a.lat)
  const dLng = rad(b.lng - a.lng)
  const h = Math.sin(dLat / 2) ** 2 + Math.cos(rad(a.lat)) * Math.cos(rad(b.lat)) * Math.sin(dLng / 2) ** 2
  return 2 * 6371 * Math.asin(Math.sqrt(h))
}

/**
 * The nearest Lagos area to a position: { area, distanceKm, inLagos }.
 * inLagos is false when even the nearest area is more than LAGOS_MATCH_LIMIT_KM away,
 * so we never pretend someone in Abuja is in Badagry.
 */
export function nearestLagosArea(lat, lng) {
  if (!Number.isFinite(lat) || !Number.isFinite(lng)) return null
  let best = null
  for (const place of lagosAreas) {
    const km = distanceKm({ lat, lng }, place)
    if (!best || km < best.distanceKm) best = { area: place.area, distanceKm: km }
  }
  return { ...best, distanceKm: Math.round(best.distanceKm * 10) / 10, inLagos: best.distanceKm <= LAGOS_MATCH_LIMIT_KM }
}
