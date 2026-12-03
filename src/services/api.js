import { getCurrentUser, requireCurrentUser, USE_MOCK } from './auth.js'
// Real API for artisan profiles, search and work images (VITE_USE_MOCK=false).
import * as remote from './providerApi.js'
// Real API for free requests: create, history, artisan inbox, reply, cancel (stage 3).
// Payment, contacts and chat below are still mock until stages 4 and 5.
import * as requestsRemote from './requestApi.js'
import { states } from '../data/locations.js'
import { demoBookings, demoProviders } from '../data/demoData.js'
import { getRequestFields, categoryGroupFor } from '../data/categories.js'
import { isCategoryEnabled } from '../data/serviceConfig.js'

import { marketplaceConfig } from '../data/marketplaceConfig.js'
const BOOKINGS_KEY = 'service-hub-bookings-v1'
const PROVIDERS_KEY = 'service-hub-providers-v1'
const IMAGE_DB = 'service-hub-work-images-v1'
const imageUrls = new Set()
const delay = (value) => new Promise((resolve) => window.setTimeout(() => resolve(value), 220))

function seedProviders() {
  return demoProviders.map((provider) => ({ ...provider, categories: provider.categories || [provider.category], categoryGroup: provider.categoryGroup || categoryGroupFor(provider.category)?.id || '', published: true }))
}

function readCustomProviders() {
  try {
    const saved = JSON.parse(window.localStorage.getItem(PROVIDERS_KEY) || '[]')
    return Array.isArray(saved) ? saved : []
  } catch {
    return []
  }
}

function allProviders() {
  // API mode: providers come from the server and are cached by providerApi.js.
  if (!USE_MOCK) return [...remote.cache.values()]
  const saved = readCustomProviders()
  const savedById = new Map(saved.map((provider) => [provider.id, provider]))
  const seeds = seedProviders().map((provider) => ({ ...provider, ...savedById.get(provider.id), services: savedById.get(provider.id)?.services || provider.services }))
  const seedIds = new Set(demoProviders.map((provider) => provider.id))
  return [...seeds, ...saved.filter((provider) => !seedIds.has(provider.id))]
}

function saveCustomProviders(providers) {
  try { window.localStorage.setItem(PROVIDERS_KEY, JSON.stringify(providers)) } catch { throw new Error('Provider profile could not be saved in this browser.') }
}

function categoriesFor(profile, service) {
  const available = new Set(profile.categories?.length ? profile.categories : [profile.category])
  const category = service.category || profile.category
  return available.has(category) ? [category] : []
}

function withStartingPrice(provider) {
  const prices = (provider.services || []).filter((service) => service.pricingType !== 'quote' && Number(service.price) > 0).map((service) => Number(service.price))
  const startingPrice = prices.length ? Math.min(...prices) : null
  return { ...provider, startingPrice, availableNow: ['Available today', 'Available this week'].includes(provider.availability) }
}

function openImageStore() {
  return new Promise((resolve, reject) => {
    const request = window.indexedDB.open(IMAGE_DB, 1)
    request.onupgradeneeded = () => request.result.createObjectStore('images')
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error)
  })
}

async function imageTransaction(mode, operation) {
  const database = await openImageStore()
  return new Promise((resolve, reject) => {
    const transaction = database.transaction('images', mode)
    operation(transaction.objectStore('images'), resolve, reject)
    transaction.oncomplete = () => database.close()
    transaction.onerror = () => { database.close(); reject(transaction.error) }
  })
}

function readBookings() {
  try {
    const stored = window.localStorage.getItem(BOOKINGS_KEY)
    if (!stored) return structuredClone(demoBookings).map(normalizeRequest)
    const parsed = JSON.parse(stored)
    if (!Array.isArray(parsed)) return structuredClone(demoBookings).map(normalizeRequest)
    // Add seeded demo requests this browser has not stored yet (e.g. after the seed data changes).
    const storedIds = new Set(parsed.map((item) => item.id))
    return [...parsed, ...structuredClone(demoBookings).filter((item) => !storedIds.has(item.id))].map(normalizeRequest)
  } catch {
    return structuredClone(demoBookings).map(normalizeRequest)
  }
}
function writeBookings(bookings) {
  try { window.localStorage.setItem(BOOKINGS_KEY, JSON.stringify(bookings)) } catch { throw new Error('Your request could not be saved in this browser.') }
}
function sorted(providers, sort) {
  const result = [...providers]
  if (sort === 'price') return result.sort((a, b) => (a.startingPrice ?? Infinity) - (b.startingPrice ?? Infinity))
  if (sort === 'rating') return result.sort((a, b) => (b.rating ?? -1) - (a.rating ?? -1) || b.reviewCount - a.reviewCount)
  return result.sort((a, b) => Number(b.availableNow) - Number(a.availableNow) || (b.rating ?? 0) - (a.rating ?? 0))
}

export async function getProviders(filters = {}) {
  if (!USE_MOCK) return remote.searchProviders(filters)
  let providers = allProviders().filter((provider) => provider.published !== false || (filters.includeUnpublished && provider.ownerAccountId === getCurrentUser()?.id)).map(publicProvider)
  // Public search only lists providers offering at least one enabled category.
  // Profiles in disabled categories are kept (direct links, owner workspace, history).
  providers = providers.filter((provider) => (provider.categories?.length ? provider.categories : [provider.category]).some(isCategoryEnabled))
  if (filters.category) providers = providers.filter((provider) => provider.categories?.includes(filters.category) || provider.category === filters.category)
  if (!filters.category && filters.categoryGroup) providers = providers.filter((provider) => provider.categoryGroup === filters.categoryGroup || provider.categories?.some((category) => categoryGroupFor(category)?.id === filters.categoryGroup))
  if (filters.state) providers = providers.filter((provider) => (provider.state || 'Lagos') === filters.state)
  if (filters.area) { const area = filters.area.trim().toLowerCase(); providers = providers.filter((provider) => [provider.baseArea, provider.area, ...(provider.serviceAreas || [])].some((value) => value?.trim().toLowerCase() === area)) }
  if (filters.maxPrice) providers = providers.filter((provider) => provider.startingPrice != null && provider.startingPrice <= Number(filters.maxPrice))
  if (filters.available) providers = providers.filter((provider) => provider.availableNow)
  if (filters.query) {
    const query = filters.query.toLowerCase().trim()
    providers = providers.filter((provider) => [provider.name, provider.trade, provider.category, ...(provider.categories || []), categoryGroupFor(provider.category)?.label || '', provider.area, ...(provider.serviceAreas || []), ...provider.services.map((service) => `${service.name} ${service.description || ''} ${Object.values(service.details || {}).join(' ')}`)].join(' ').toLowerCase().includes(query))
  }
  return delay(sorted(providers, filters.sort))
}
export async function getProvider(id, { includeUnpublished = false } = {}) {
  if (!USE_MOCK) return remote.getProvider(id, { includeUnpublished })
  const provider = allProviders().find((item) => item.id === id && (item.published !== false || (includeUnpublished && item.ownerAccountId === getCurrentUser()?.id)))
  return delay(provider ? publicProvider(provider) : null)
}

export async function createProvider(profile) {
  const account = requireCurrentUser()
  if (!USE_MOCK) return remote.createProvider(profile)
  if (allProviders().some((item) => item.ownerAccountId === account.id)) throw new Error('You already have a provider profile. Edit it in your workspace.')
  profile = { ...profile, fullName: account.fullName, email: account.email }
  if (!profile.fullName?.trim() || !profile.email?.trim() || !profile.phone?.trim() || !profile.category || !profile.introduction?.trim() || !profile.baseArea || !profile.services?.length) {
    throw new Error('Complete the required account and professional profile fields before publishing.')
  }
  if (!isCategoryEnabled(profile.category)) throw new Error('That service category is not open for new providers yet.')
  if (profile.services.some((service) => !service.name?.trim() || !service.description?.trim() || !categoriesFor(profile, service).length || !['fixed', 'starting', 'quote'].includes(service.pricingType) || (service.pricingType !== 'quote' && (!Number.isFinite(Number(service.price)) || Number(service.price) <= 0)))) {
    throw new Error('Each service needs a name, description and valid pricing.')
  }
  const custom = readCustomProviders()
  const id = `provider-${crypto.randomUUID()}`
  const provider = {
    id,
    ownerAccountId: account.id,
    name: profile.displayName?.trim() || profile.fullName.trim(),
    fullName: profile.fullName.trim(),
    email: profile.email.trim(),
    phone: profile.phone.trim(),
    trade: profile.trade || profile.category,
    category: profile.category,
    categories: [...new Set(profile.categories?.length ? profile.categories : [profile.category])],
    categoryGroup: categoryGroupFor(profile.category)?.id || '',
    state: profile.state || 'Lagos',
    area: profile.baseArea,
    baseArea: profile.baseArea,
    serviceAreas: [...new Set(profile.serviceAreas || [profile.baseArea])],
    experience: profile.experience,
    experienceYears: Number(profile.experienceYears) || 0,
    bio: profile.introduction.trim(),
    introduction: profile.introduction.trim(),
    availability: profile.availability,
    availableNow: ['Available today', 'Available this week'].includes(profile.availability),
    rating: null,
    reviewCount: 0,
    reviews: [],
    work: profile.work || [],
    services: profile.services.map((service) => ({ ...service, category: service.category || profile.category, id: service.id || `service-${crypto.randomUUID()}`, price: service.pricingType === 'quote' ? null : Number(service.price) })),
    published: false,
    createdAt: new Date().toISOString(),
    isDemoAccount: true,
    isSelfListed: true,
  }
  saveCustomProviders([...custom, provider])
  return delay(withStartingPrice(provider))
}

export async function updateProvider(id, changes) {
  if (!USE_MOCK) { requireCurrentUser(); return remote.updateProvider(id, changes) }
  requireOwnedProvider(id)
  const providers = readCustomProviders()
  const index = providers.findIndex((provider) => provider.id === id)
  const current = allProviders().find((provider) => provider.id === id)
  if (!current) throw new Error('Provider profile not found.')
  const updated = {
    ...current,
    ...changes,
    serviceAreas: (changes.serviceAreas || current.serviceAreas || []).map((area) => area.trim()).filter(Boolean),
    id: current.id,
    ownerAccountId: current.ownerAccountId,
    name: changes.displayName?.trim() || changes.name?.trim() || current.name,
    area: changes.baseArea || changes.area || current.area,
    trade: changes.category || current.trade,
    categoryGroup: categoryGroupFor(changes.category || current.category)?.id || current.categoryGroup || '',
    updatedAt: new Date().toISOString(),
  }
  delete updated.password
  delete updated.confirmPassword
  if (changes.categories) updated.categories = [...new Set(changes.categories)]
  else if (changes.category) updated.categories = [...new Set([changes.category, ...(current.categories || [])])]
  if (changes.services) updated.services = changes.services.map((service) => ({ ...service, category: service.category || changes.category || current.category, id: service.id || `service-${crypto.randomUUID()}`, price: service.pricingType === 'quote' ? null : Number(service.price) }))
  if (index < 0) providers.push(updated)
  else providers[index] = updated
  saveCustomProviders(providers)
  return delay(withStartingPrice(updated))
}

export async function publishProvider(id, published = true) {
  if (!USE_MOCK) { requireCurrentUser(); return remote.publishProvider(id, published) }
  return updateProvider(id, { published })
}

export async function getOwnedProvider() {
  const account = requireCurrentUser()
  if (!USE_MOCK) return remote.getOwnedProvider()
  return delay(allProviders().find((item) => item.ownerAccountId === account.id) || null)
}
function requireOwnedProvider(id) {
  const account = requireCurrentUser()
  const provider = requireProvider(id)
  if (provider.ownerAccountId !== account.id) throw new Error('This provider profile belongs to another account.')
  return provider
}

export async function getDemoProviders() {
  requireCurrentUser()
  if (!USE_MOCK) return remote.getDemoProviders()
  return delay(seedProviders().map(publicProvider))
}
export function selectDemoProvider(providerId) {
  const account = requireCurrentUser()
  if (!demoProviders.some((provider) => provider.id === providerId)) throw new Error('Choose a seeded demo provider.')
  window.sessionStorage.setItem('service-hub-demo-provider', JSON.stringify({ accountId: account.id, providerId }))
}
export function leaveDemoProvider() { window.sessionStorage.removeItem('service-hub-demo-provider') }
function requireRequestProvider(providerId) {
  const account = requireCurrentUser()
  const provider = requireProvider(providerId)
  if (provider.ownerAccountId === account.id) return false
  let selected
  try { selected = JSON.parse(window.sessionStorage.getItem('service-hub-demo-provider') || 'null') } catch { /* Invalid demo selection is denied. */ }
  if (selected?.accountId === account.id && selected.providerId === providerId && demoProviders.some((item) => item.id === providerId)) return true
  throw new Error('This provider profile belongs to another account.')
}
function demoRequestVisible(item, accountId) {
  return item.customerId === accountId || (item.demo === true && item.customerId === 'demo-customer')
}

export async function saveWorkImage(file) {
  const account = requireCurrentUser()
  if (!file || !['image/jpeg', 'image/png', 'image/webp'].includes(file.type)) throw new Error('Choose a JPG, PNG or WebP image.')
  if (file.size > 5 * 1024 * 1024) throw new Error('Each image must be 5 MB or smaller.')
  if (!USE_MOCK) return remote.saveWorkImage(file)
  const id = `work-${crypto.randomUUID()}`
  await imageTransaction('readwrite', (store, resolve, reject) => {
    const request = store.put(file, id)
    request.onsuccess = () => resolve(id)
    request.onerror = () => reject(request.error)
  })
  const owners = JSON.parse(window.localStorage.getItem('service-hub-image-owners-v1') || '{}')
  window.localStorage.setItem('service-hub-image-owners-v1', JSON.stringify({ ...owners, [id]: account.id }))
  return id
}

export async function getWorkImageUrl(id) {
  if (!USE_MOCK) return remote.workImageUrl(id)
  try {
    const owners = JSON.parse(window.localStorage.getItem('service-hub-image-owners-v1') || '{}')
    const publiclyListed = allProviders().some((provider) => provider.published !== false && provider.work?.some((item) => item.imageId === id))
    if (!publiclyListed && (!getCurrentUser() || owners[id] !== getCurrentUser().id)) return null
    const blob = await imageTransaction('readonly', (store, resolve, reject) => {
      const request = store.get(id)
      request.onsuccess = () => resolve(request.result || null)
      request.onerror = () => reject(request.error)
    })
    if (!blob) return null
    const url = URL.createObjectURL(blob)
    imageUrls.add(url)
    return url
  } catch {
    return null
  }
}

export async function deleteWorkImage(id) {
  const account = requireCurrentUser()
  if (!USE_MOCK) return remote.deleteWorkImage(id)
  const owners = JSON.parse(window.localStorage.getItem('service-hub-image-owners-v1') || '{}')
  if (owners[id] !== account.id) throw new Error('This work image belongs to another account.')
  await imageTransaction('readwrite', (store, resolve, reject) => {
    const request = store.delete(id)
    request.onsuccess = () => resolve(true)
    request.onerror = () => reject(request.error)
  })
}

export function releaseWorkImageUrl(url) {
  if (imageUrls.has(url)) {
    URL.revokeObjectURL(url)
    imageUrls.delete(url)
  }
}

export async function createBooking(payload) {
  const account = requireCurrentUser()
  // The server validates everything again; client checks below are mock-only.
  if (!USE_MOCK) return requestsRemote.createRequest(payload)
  const provider = allProviders().find((item) => item.id === payload.providerId && item.published !== false)
  if (!provider) throw new Error('This provider is no longer available.')
  if (!payload.customerName?.trim() || !/^\+?[0-9\s()-]{8,18}$/.test(payload.phone?.trim() || '')) throw new Error('Enter your name and a valid phone number.')
  const service = provider.services.find((item) => item.name === payload.service && (item.category || provider.category) === payload.serviceCategory)
  if (!service) throw new Error('Choose a valid service from this provider.')
  for (const field of getRequestFields(payload.serviceCategory)) {
    const value = payload.answers?.[field.key]
    if (field.required && !String(value ?? '').trim()) throw new Error(`Complete: ${field.label}.`)
    if (value && field.type === 'number' && (!Number.isFinite(Number(value)) || Number(value) < (field.min || 0))) throw new Error(`Enter a valid ${field.label.toLowerCase()}.`)
    if (value && field.type === 'date' && !/^\d{4}-\d{2}-\d{2}$/.test(value)) throw new Error('Choose a valid date.')
    if (value && field.type === 'select' && !field.options.includes(value)) throw new Error(`Choose a valid ${field.label.toLowerCase()}.`)
  }
  const online = payload.answers?.lessonFormat === 'Online'
  if (!online && (!payload.area?.trim() || !payload.address?.trim() || payload.state !== (provider.state || 'Lagos'))) throw new Error('Enter a service location in the provider state.')
  if (payload.date && !/^\d{4}-\d{2}-\d{2}$/.test(payload.date)) throw new Error('Choose a valid date.')
  if (payload.time && !/^\d{2}:\d{2}$/.test(payload.time)) throw new Error('Choose a valid time.')
  if (payload.budget && (!Number.isFinite(Number(payload.budget)) || Number(payload.budget) <= 0)) throw new Error('Enter a positive budget.')
  const booking = { ...payload, customerId: account.id, connection: { state: 'unpaid' }, messages: [], servicePrice: service.pricingType === 'quote' ? null : Number(service.price), pricingType: service.pricingType, id: `SH-${crypto.randomUUID()}`, providerName: provider.name, status: 'pending', createdAt: new Date().toISOString(), demo: false }
  writeBookings([booking, ...readBookings()])
  return delay(booking)
}
const hiddenContactKeys = /^(?:phone|email|fullName|customerName|address|password|confirmPassword|social.*|.*Url|.*Link|website|instagram|facebook|whatsapp|twitter|contact.*)$/i
export function redactContactText(value, protectedValues = []) {
  let text = String(value ?? '')
  for (const secret of protectedValues.filter(Boolean).sort((a, b) => b.length - a.length)) {
    text = text.replace(new RegExp(String(secret).replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), 'gi'), '[private]')
  }
  return text
    .replace(/(?:https?:\/\/|www\.)[^\s]+|[\w.+-]+@[\w.-]+\.[a-z]{2,}|(?:mailto|tel):[^\s]+/gi, '[contact hidden]')
    .replace(/(?:\+?\d[\s().-]*){8,}/g, '[contact hidden]')
    .replace(/@[\w.]+|\b(?:[a-z0-9-]+\.)+(?:com|net|org|ng|io|me|co|app)\b[^\s]*/gi, '[contact hidden]')
    .replace(/\b(?:call|email|whatsapp|contact|dm|instagram|facebook|telegram|tiktok|reach me|my name|i am|address|street|road|avenue|close|crescent|estate)\b[^.!?\n]*/gi, '[private details hidden]')
}
function publicTree(value) {
  if (typeof value === 'string') return redactContactText(value)
  if (Array.isArray(value)) return value.map(publicTree)
  if (value && typeof value === 'object') return Object.fromEntries(Object.entries(value).filter(([key]) => !hiddenContactKeys.test(key)).map(([key, item]) => [key, /^(?:id|imageId|createdAt|updatedAt)$/.test(key) ? item : publicTree(item)]))
  return value
}
function publicProvider(provider) { const { ownerAccountId: _owner, ...safe } = provider; return publicTree(withStartingPrice(safe)) }
function requestPreview(booking) {
  const provider = requireProvider(booking.providerId)
  const secrets = [booking.customerName, ...(booking.customerName || '').split(/\s+/).filter((part) => part.length > 2), booking.phone, booking.email, booking.address !== 'Online' ? booking.address : '']
  const clean = (value) => redactContactText(value, secrets)
  const answers = Object.fromEntries(getRequestFields(booking.serviceCategory || provider.category).filter((field) => booking.answers?.[field.key] != null).map((field) => [field.key, field.type === 'date' ? (/^\d{4}-\d{2}-\d{2}$/.test(booking.answers[field.key]) ? booking.answers[field.key] : '') : clean(booking.answers[field.key])]))
  // Explicit DTO: never spread a customer record into a locked response.
  return { id: booking.id, service: clean(booking.service), serviceCategory: booking.serviceCategory || provider.category, state: states.includes(booking.state) ? booking.state : provider.state || 'Lagos', area: clean(booking.area), date: /^\d{4}-\d{2}-\d{2}$/.test(booking.date || '') ? booking.date : '', time: /^\d{2}:\d{2}$/.test(booking.time || '') ? booking.time : '', budget: Number(booking.budget) > 0 ? Number(booking.budget) : null, description: clean(booking.description), answers, status: booking.status, communicationAvailable: false, connectionFee: getConnectionFee(), connection: booking.connection, jobStatus: booking.jobStatus }
}

// All payment and access operations here are browser simulations, not security.
// demoMode: mock mode only ever simulates payments. In API mode the server says which gateway is on.
// API mode: the server owns the fee and says whether payments are simulated.
// loadServerSettings() fills this in at start-up; until then the configured value is shown.
let serverFee = null
export async function loadServerSettings() {
  if (USE_MOCK) return
  try { serverFee = await requestsRemote.getServerFee(); window.dispatchEvent?.(new Event('service-hub-settings-loaded')) } catch { /* keep the default */ }
}
export function getConnectionFee() {
  if (!USE_MOCK && serverFee) return { amount: serverFee.amountKobo / 100, currency: serverFee.currency, illustrative: serverFee.illustrative, enabled: true, demoMode: Boolean(serverFee.demoMode) }
  return { amount: marketplaceConfig.connectionFee, currency: marketplaceConfig.currency, illustrative: true, enabled: marketplaceConfig.connectionFeeEnabled, demoMode: USE_MOCK }
}
// With the fee on: available → customer pays (simulated) → connected.
// With the fee off, "available" means the artisan accepted: contact opens immediately.
const feeEnabled = () => marketplaceConfig.connectionFeeEnabled
const contactLockedMessage = () => feeEnabled() ? 'Communication opens only after connection-fee confirmation.' : 'Contact details are shared only after the artisan accepts the request.'
const chatLockedMessage = () => feeEnabled() ? 'Communication is not available before fee confirmation.' : 'Messaging is not available until the artisan accepts the request.'
const noFeeConnection = (at) => ({ state: 'not_required', confirmedAt: at })
export function getCustomerId() { return requireCurrentUser().id }
function normalizeRequest(item) {
  const legacy = ['accepted', 'in_progress', 'completed'].includes(item.status)
  const normalized = { ...item, customerId: item.customerId || 'demo-customer', status: legacy ? 'archived' : item.status, jobStatus: item.jobStatus || (legacy ? item.status : 'not_agreed'), connection: item.connection || { state: 'unpaid' }, messages: item.messages || [] }
  if (!feeEnabled() && normalized.status === 'available') return { ...normalized, status: 'connected', connection: noFeeConnection(normalized.respondedAt || normalized.updatedAt || normalized.createdAt) }
  return normalized
}
function requireProvider(providerId) {
  const provider = allProviders().find((item) => item.id === providerId)
  if (!provider) throw new Error('Provider profile not found.')
  return provider
}
function findRequest(requestId) {
  const item = readBookings().find((request) => request.id === requestId)
  if (!item) throw new Error('Request not found.')
  return normalizeRequest(item)
}
function authorize(item, actor) {
  const account = requireCurrentUser()
  if (actor?.role === 'customer' && actor.customerId && actor.customerId !== account.id) throw new Error('This request belongs to another customer.')
  if (actor.role === 'provider') {
    const demo = requireRequestProvider(actor.providerId)
    if (item.providerId !== actor.providerId) throw new Error('This request belongs to another provider.')
    if (demo && !demoRequestVisible(item, account.id)) throw new Error('This request belongs to another customer.')
  }
  else if (actor.role === 'customer') { if (item.customerId !== (actor.customerId || getCustomerId())) throw new Error('This request belongs to another customer.') }
  else throw new Error('Choose a valid request actor.')
}
function hasConnection(item) { return ['simulated_confirmed', 'not_required'].includes(item.connection.state) }
function customerView(item) {
  const provider = allProviders().find((entry) => entry.id === item.providerId)
  const { messages: _messages, ...safe } = item
  return { ...safe, provider: provider ? publicProvider(provider) : null, connectionFee: getConnectionFee(), communicationAvailable: hasConnection(item) }
}
function providerView(item) {
  if (!hasConnection(item)) return requestPreview(item)
  const { messages: _messages, ...safe } = item
  return { ...safe, provider: publicProvider(requireProvider(item.providerId)), connectionFee: getConnectionFee(), communicationAvailable: true }
}
export async function getBookings({ customerId = getCustomerId() } = {}) {
  if (customerId !== getCustomerId()) throw new Error('This request belongs to another customer.')
  if (!USE_MOCK) return requestsRemote.getRequests()
  return delay(readBookings().map(normalizeRequest).filter((item) => item.customerId === customerId).map(customerView))
}
export async function getBooking(id, { customerId = getCustomerId() } = {}) {
  requireCurrentUser()
  if (!USE_MOCK) return requestsRemote.getRequest(id)
  const found = readBookings().find((item) => item.id === id)
  if (!found) return delay(null)
  const item = normalizeRequest(found); authorize(item, { role: 'customer', customerId })
  return delay(customerView(item))
}
export async function getProviderRequests(providerId) {
  if (!USE_MOCK) { requireCurrentUser(); return requestsRemote.getProviderRequests(providerId) }
  const demo = requireRequestProvider(providerId)
  const accountId = getCustomerId()
  return delay(readBookings().map(normalizeRequest).filter((item) => item.providerId === providerId && (!demo || demoRequestVisible(item, accountId))).map(providerView))
}
function mutateRequest(id, operation) {
  const run = () => {
    const records = readBookings().map(normalizeRequest)
    const index = records.findIndex((item) => item.id === id)
    if (index < 0) throw new Error('Request not found.')
    const result = operation(records[index])
    records[index] = { ...result, updatedAt: new Date().toISOString() }
    writeBookings(records)
    window.dispatchEvent?.(new Event('service-hub-requests-changed'))
    return records[index]
  }
  return globalThis.navigator?.locks ? navigator.locks.request('service-hub-request-state', run) : run()
}
export async function respondToRequest(providerId, requestId, response) {
  // The server finds the artisan from the session; providerId is not trusted.
  if (!USE_MOCK) { requireCurrentUser(); return requestsRemote.respondToRequest(requestId, response) }
  const updated = await mutateRequest(requestId, (item) => {
    authorize(item, { role: 'provider', providerId })
    if (!['available', 'declined'].includes(response)) throw new Error('Choose an availability response.')
    if (item.status === response || (response === 'available' && item.status === 'connected' && item.connection.state === 'not_required')) return item
    if (item.status !== 'pending') throw new Error('This request has already received a response.')
    const respondedAt = new Date().toISOString()
    if (response === 'available' && !feeEnabled()) return { ...item, status: 'connected', connection: noFeeConnection(respondedAt), respondedAt }
    return { ...item, status: response, respondedAt }
  })
  return delay(providerView(updated))
}
export async function simulateConnectionPayment(requestId, { customerId = getCustomerId() } = {}) {
  // API mode: start a server checkout; the page then opens the demo checkout or Paystack.
  if (!USE_MOCK) { requireCurrentUser(); return { redirectTo: await requestsRemote.startCheckout(requestId) } }
  if (!feeEnabled()) throw new Error('There is no connection fee. Contact opens when the artisan accepts.')
  let newlyConfirmed = false
  const updated = await mutateRequest(requestId, (item) => {
    authorize(item, { role: 'customer', customerId })
    if (hasConnection(item)) return item
    if (item.status !== 'available') throw new Error('The provider must be available before you can continue.')
    requireProvider(item.providerId)
    newlyConfirmed = true
    return { ...item, status: 'connected', connection: { state: 'simulated_confirmed', amount: marketplaceConfig.connectionFee, currency: marketplaceConfig.currency, confirmedAt: new Date().toISOString(), simulation: true } }
  })
  return delay({ request: customerView(updated), newlyConfirmed })
}
export async function updateBookingStatus(id, status, { providerId, customerId = getCustomerId() } = {}) {
  if (providerId && ['available', 'declined'].includes(status)) return respondToRequest(providerId, id, status)
  if (!USE_MOCK) {
    if (status === 'cancelled' && !providerId) { requireCurrentUser(); return requestsRemote.cancelRequest(id) }
    // Job steps: either person in the paid pair (the server checks).
    requireCurrentUser(); await requestsRemote.setJobStatus(id, status)
    return providerId ? null : requestsRemote.getRequest(id)
  }
  const updated = await mutateRequest(id, (item) => {
    authorize(item, providerId ? { role: 'provider', providerId } : { role: 'customer', customerId })
    if (status === 'cancelled' && !providerId && ['pending', 'available'].includes(item.status)) return { ...item, status }
    // Job fulfilment is separate from availability and the connection fee. Either person in the connected pair can move it on.
    if (hasConnection(item) && ['connected', 'refund_required'].includes(item.status)) {
      const transitions = { not_agreed: ['accepted'], accepted: ['in_progress'], in_progress: ['completed'] }
      if (transitions[item.jobStatus]?.includes(status)) return { ...item, jobStatus: status }
    }
    throw new Error('This action is not available for the current request state.')
  })
  return delay(providerId ? providerView(updated) : customerView(updated))
}
export async function getRequestContact(requestId, actor) {
  if (!USE_MOCK) return requestsRemote.getContact(requestId)
  const item = findRequest(requestId); authorize(item, actor)
  if (!hasConnection(item)) throw new Error(contactLockedMessage())
  if (actor.role === 'provider') return delay({ name: item.customerName, phone: item.phone || '', email: item.email || '', address: item.address || '' })
  const provider = requireProvider(item.providerId)
  return delay({ name: provider.name, phone: provider.phone || '', email: provider.email || '' })
}
export async function getRequestMessages(requestId, actor) {
  if (!USE_MOCK) return requestsRemote.getMessages(requestId)
  const item = findRequest(requestId); authorize(item, actor)
  if (!hasConnection(item)) throw new Error(chatLockedMessage())
  return delay(item.messages)
}
export async function sendRequestMessage(requestId, actor, text, clientMessageId) {
  if (!USE_MOCK) return requestsRemote.sendMessage(requestId, text, clientMessageId)
  const body = String(text || '').trim()
  if (!body || body.length > 2000) throw new Error('Write a message between 1 and 2,000 characters.')
  const updated = await mutateRequest(requestId, (item) => {
    authorize(item, actor)
    if (!hasConnection(item)) throw new Error(chatLockedMessage())
    return { ...item, messages: [...item.messages, { id: crypto.randomUUID(), role: actor.role, body, createdAt: new Date().toISOString() }] }
  })
  return delay(updated.messages)
}
export async function requestConnectionRefund(requestId, reason, { customerId = getCustomerId() } = {}) {
  if (!USE_MOCK) { requireCurrentUser(); await requestsRemote.openSupport(requestId, reason); return requestsRemote.getRequest(requestId) }
  if (!feeEnabled()) throw new Error('There is no connection fee to refund. Use Contact us for help with this request.')
  if (String(reason || '').trim().length < 10) throw new Error('Explain what happened in at least 10 characters.')
  const updated = await mutateRequest(requestId, (item) => {
    authorize(item, { role: 'customer', customerId })
    if (!hasConnection(item)) throw new Error('This request has no confirmed connection fee.')
    if (item.status === 'refund_required') return item
    if (item.status !== 'connected') throw new Error('Support review is not available for this state.')
    return { ...item, status: 'refund_required', support: { state: 'local_review_required', reason: String(reason).trim(), requestedAt: new Date().toISOString() } }
  })
  return delay(customerView(updated))
}
export async function submitContactMessage(values) {
  if (!USE_MOCK) { const receipt = await requestsRemote.submitContact(values); return { savedLocally: false, received: receipt.received, delivered: receipt.delivered, message: receipt.message } }
  if (!values.name?.trim() || !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(values.email || '') || String(values.message || '').trim().length < 10) throw new Error('Enter your name, a valid email and a message of at least 10 characters.')
  const messages = JSON.parse(window.localStorage.getItem('service-hub-contact-drafts') || '[]')
  window.localStorage.setItem('service-hub-contact-drafts', JSON.stringify([...messages, { name: values.name.trim(), email: values.email.trim(), message: values.message.trim(), requestId: values.requestId || '', createdAt: new Date().toISOString() }]))
  return delay({ savedLocally: true, delivered: false })
}
export async function resetDemoData() {
  window.localStorage.removeItem(PROVIDERS_KEY)
  window.localStorage.removeItem('service-hub-image-owners-v1')
  // Reset only simulated connection/message/support state, preserving request history.
  writeBookings(readBookings().map(normalizeRequest).map((item) => ({ ...item, status: ['connected', 'refund_required', 'refunded'].includes(item.status) ? (item.jobStatus === 'completed' ? 'archived' : 'available') : item.status, connection: { state: 'unpaid' }, messages: [], support: null })))
  for (const url of imageUrls) URL.revokeObjectURL(url)
  imageUrls.clear()
  try { await imageTransaction('readwrite', (store, resolve) => { store.clear(); resolve(true) }) } catch {}
  return delay(true)
}

// Stage 4 payment pages (API mode only).
export const { getDemoCheckout, completeDemoCheckout, verifyPayment } = requestsRemote
// Stage 6 staff page (API mode only).
export const { getSupportQueue, decideCase, refundOrder, checkRefund } = requestsRemote
// The /admin area (API mode only).
export const { getAdminArtisans, setArtisanVerification, setArtisanPublished, getContactMessages, markContactHandled, getAdminStats, getAuditTrail, getServerFee } = requestsRemote
export const { getMfaStatus, startMfaSetup, enableMfa, verifyMfa, getPhotosForReview, moderatePhoto } = requestsRemote
// Reviews (API mode).
export const { getRequestReview, createReview, replyToReview, getProviderReviews, getReviewsForStaff, setReviewHidden } = requestsRemote
