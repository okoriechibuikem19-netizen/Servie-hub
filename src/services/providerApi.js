// Artisan profiles, search and work images through the Spring Boot API
// (used when VITE_USE_MOCK=false). api.js calls these instead of its
// localStorage versions.
//
// The server works in kobo (₦1 = 100 kobo) and names fields slightly
// differently; fromApi()/toApi() translate so the pages keep using the same
// provider shape as in mock mode (price in naira, name, category, …).
//
// Every profile the server returns is also kept in `cache`, because the
// request/booking features are still mock (stage 3) and need to look providers
// up synchronously.
import { categoryGroupFor } from '../data/categories.js'
import { apiUrl, http, HttpError } from './http.js'

export const cache = new Map()

const toKobo = (naira) => (naira == null || naira === '' ? null : Math.round(Number(naira) * 100))
const toNaira = (kobo) => (kobo == null ? null : kobo / 100)

/** Server profile (public or owner view) → the shape the pages use. */
export function fromApi(dto) {
  const years = dto.experienceYears || 0
  const provider = {
    id: dto.id,
    name: dto.displayName,
    fullName: dto.displayName,
    trade: dto.primaryCategory,
    category: dto.primaryCategory,
    categories: dto.categories || [dto.primaryCategory],
    categoryGroup: categoryGroupFor(dto.primaryCategory)?.id || '',
    state: dto.state || 'Lagos',
    area: dto.baseArea,
    baseArea: dto.baseArea,
    serviceAreas: dto.serviceAreas || [],
    availability: dto.availability,
    availableNow: Boolean(dto.availableNow),
    bio: dto.bio,
    introduction: dto.bio,
    experienceYears: years,
    experience: years ? `${years} years` : '',
    services: (dto.services || []).map((s) => ({ id: s.id, category: s.category, name: s.name, description: s.description, pricingType: s.pricingType, price: toNaira(s.priceKobo), details: s.details || {} })),
    startingPrice: toNaira(dto.startingPriceKobo),
    work: (dto.work || []).map((w) => ({ id: w.imageId, imageId: w.imageId, caption: w.caption || '' })),
    rating: dto.rating ?? null,
    reviewCount: dto.reviewCount || 0,
    reviews: [],
    jobsCompleted: dto.jobsCompleted || 0,
    // "ID and guarantor checked" is only shown when an admin recorded both.
    idChecked: Boolean(dto.idChecked && dto.guarantorChecked),
    isDemoAccount: Boolean(dto.demo),
    published: dto.published ?? true,
  }
  // Owner-only fields (present only in GET /me/provider and owner responses).
  if (dto.ownerAccountId) provider.ownerAccountId = dto.ownerAccountId
  if (dto.phone) provider.phone = dto.phone
  // Merge so a public copy never erases owner fields already cached.
  const merged = { ...cache.get(dto.id), ...provider }
  cache.set(dto.id, merged)
  return merged
}

const serviceToApi = (s, fallbackCategory) => ({
  id: s.id || undefined,
  category: s.category || fallbackCategory,
  name: s.name,
  description: s.description,
  pricingType: s.pricingType,
  priceKobo: s.pricingType === 'quote' ? null : toKobo(s.price),
  details: Object.fromEntries(Object.entries(s.details || {}).filter(([, value]) => value)),
})
// Work examples without a photo are not stored by the server.
const workToApi = (work) => (work || []).filter((w) => w.imageId).map((w) => ({ imageId: w.imageId, caption: w.caption || w.title || '' }))

/** The page's profile or changes → the server's request body (only fields that are present). */
function toApi(values) {
  const body = {}
  const name = values.displayName ?? values.name
  if (name !== undefined) body.displayName = name
  if (values.category !== undefined) body.primaryCategory = values.category
  if (values.categories !== undefined) body.categories = values.categories
  const bio = values.introduction ?? values.bio
  if (bio !== undefined) body.bio = bio
  if (values.experienceYears !== undefined && values.experienceYears !== '') body.experienceYears = Number(values.experienceYears) || 0
  if (values.state !== undefined) body.state = values.state
  const baseArea = values.baseArea ?? values.area
  if (baseArea !== undefined) body.baseArea = baseArea
  if (values.serviceAreas !== undefined) body.serviceAreas = values.serviceAreas
  if (values.availability !== undefined) body.availability = values.availability
  if (values.phone !== undefined) body.phone = values.phone
  if (values.services !== undefined) body.services = values.services.map((s) => serviceToApi(s, values.category))
  if (values.work !== undefined) body.work = workToApi(values.work)
  return body
}

export async function searchProviders(filters = {}) {
  const params = new URLSearchParams({ size: '50', sort: filters.sort || 'recommended' })
  if (filters.category) params.set('category', filters.category)
  if (filters.state) params.set('state', filters.state)
  if (filters.area) params.set('area', filters.area)
  if (filters.maxPrice) params.set('maxPriceKobo', String(toKobo(filters.maxPrice)))
  if (filters.available) params.set('available', 'true')
  if (filters.query) params.set('q', filters.query)
  const page = await http.get(`/providers?${params}`)
  return page.items.map(fromApi)
}

export async function getProvider(id, { includeUnpublished = false } = {}) {
  try {
    return fromApi(await http.get(`/providers/${encodeURIComponent(id)}`))
  }
  catch (error) {
    if (!(error instanceof HttpError) || error.status !== 404) throw error
    // An unpublished profile is only visible to its owner (workspace preview).
    if (includeUnpublished) {
      const own = await getOwnedProvider().catch(() => null)
      if (own?.id === id) return own
    }
    return null
  }
}

export async function getOwnedProvider() {
  try {
    return fromApi(await http.get('/me/provider'))
  }
  catch (error) {
    if (error instanceof HttpError && error.status === 404) return null
    throw error
  }
}

export async function createProvider(profile) {
  return fromApi(await http.post('/providers', toApi(profile)))
}

export async function updateProvider(id, changes) {
  const { published, ...rest } = changes
  let result = null
  const body = toApi(rest)
  if (Object.keys(body).length) result = fromApi(await http.patch(`/providers/${encodeURIComponent(id)}`, body))
  if (published !== undefined) result = await publishProvider(id, published)
  return result || cache.get(id)
}

export async function publishProvider(id, published = true) {
  return fromApi(await http.post(`/providers/${encodeURIComponent(id)}/publication`, { published }))
}

/** The seeded demo artisans (marked demo by the server). */
export async function getDemoProviders() {
  return (await searchProviders({ sort: 'recommended' })).filter((provider) => provider.isDemoAccount)
}

/** Makes sure these providers are cached, for the mock request features. */
export async function ensureCached(ids) {
  const missing = [...new Set(ids)].filter((id) => id && !cache.has(id))
  await Promise.all(missing.map((id) => getProvider(id).catch(() => null)))
}

export async function saveWorkImage(file) {
  const form = new FormData()
  form.append('file', file)
  return (await http.upload('/work-images', form)).id
}

/** The server checks visibility (owner, or attached to a published profile). */
export function workImageUrl(id) {
  return apiUrl(`/work-images/${encodeURIComponent(id)}`)
}

export async function deleteWorkImage(id) {
  await http.delete(`/work-images/${encodeURIComponent(id)}`)
}
