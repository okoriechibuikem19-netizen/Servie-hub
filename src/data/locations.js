export const states = ['Abia', 'Adamawa', 'Akwa Ibom', 'Anambra', 'Bauchi', 'Bayelsa', 'Benue', 'Borno', 'Cross River', 'Delta', 'Ebonyi', 'Edo', 'Ekiti', 'Enugu', 'FCT', 'Gombe', 'Imo', 'Jigawa', 'Kaduna', 'Kano', 'Katsina', 'Kebbi', 'Kogi', 'Kwara', 'Lagos', 'Nasarawa', 'Niger', 'Ogun', 'Ondo', 'Osun', 'Oyo', 'Plateau', 'Rivers', 'Sokoto', 'Taraba', 'Yobe', 'Zamfara']
const key = 'service-hub-search-location-v1'
export function readLocation() {
  try { const value = JSON.parse(localStorage.getItem(key) || '{}'); return { state: states.includes(value.state) ? value.state : '', area: typeof value.area === 'string' ? value.area : '' } } catch { return { state: '', area: '' } }
}
export function saveLocation(value) { try { localStorage.setItem(key, JSON.stringify(value)) } catch { /* Search works without storage. */ } }
