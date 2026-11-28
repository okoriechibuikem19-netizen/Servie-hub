export function createServiceDraft(category = '') {
  return { id: `service-${crypto.randomUUID()}`, category, name: '', description: '', pricingType: 'starting', price: '', details: {} }
}
