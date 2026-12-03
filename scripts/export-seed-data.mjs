// Exports the frontend's category list and demo artisans as JSON for the
// backend, so both sides share one source of truth.
//
//   node scripts/export-seed-data.mjs
//
// Writes:
//   backend/src/main/resources/catalog/categories.json  (read by migrations V004 and V005)
//   backend/src/main/resources/demo/providers.json      (read by DemoDataSeeder, local profile only)
// Prices are converted from naira to kobo (whole numbers) here.
import { mkdir, writeFile } from 'node:fs/promises'
import { allServiceGroups, getRequestFields } from '../src/data/categories.js'
import { enabledCategories } from '../src/data/serviceConfig.js'
import { demoProviders } from '../src/data/demoData.js'

const slugify = (name) => name.toLowerCase().replace(/&/g, 'and').replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')

let order = 0
const categories = allServiceGroups.flatMap((group) => group.categories.map((name) => ({
  slug: slugify(name),
  name,
  groupId: group.id,
  groupLabel: group.label,
  enabled: enabledCategories.includes(name),
  sortOrder: ++order,
  // The questions the request form asks for this category; the server validates answers against them.
  questions: getRequestFields(name).map(({ key, label, type, required, options, min }) => ({ key, label, type, required: Boolean(required), options: options || null, min: min ?? null })),
})))

const providers = demoProviders.map((provider) => ({
  id: provider.id,
  displayName: provider.name,
  primaryCategory: provider.category,
  categories: provider.categories,
  bio: provider.bio,
  experienceYears: provider.experienceYears || 0,
  state: provider.state || 'Lagos',
  baseArea: provider.baseArea || provider.area,
  serviceAreas: provider.serviceAreas,
  availability: provider.availability,
  services: provider.services.map((service) => ({
    id: service.id,
    category: service.category,
    name: service.name,
    description: service.description,
    pricingType: service.pricingType,
    priceKobo: service.price == null ? null : Math.round(Number(service.price) * 100),
    details: service.details || {},
  })),
}))

const base = new URL('../backend/src/main/resources/', import.meta.url)
await mkdir(new URL('catalog/', base), { recursive: true })
await mkdir(new URL('demo/', base), { recursive: true })
await writeFile(new URL('catalog/categories.json', base), JSON.stringify(categories, null, 2) + '\n')
await writeFile(new URL('demo/providers.json', base), JSON.stringify(providers, null, 2) + '\n')
console.log(`categories: ${categories.length} (${categories.filter((c) => c.enabled).length} enabled), demo providers: ${providers.length}`)
