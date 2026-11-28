import LocationFields from '../components/LocationFields.jsx'
import { readLocation, saveLocation } from '../data/locations.js'
import { useEffect, useState } from 'react'
import { Filter, MapPin, Search, SlidersHorizontal } from 'lucide-react'
import { useSearchParams } from 'react-router-dom'
import ProviderCard from '../components/ProviderCard.jsx'
import { categories, serviceGroups } from '../data/categories.js'
import { getProviders } from '../services/api.js'


export default function ProvidersPage() {
  const [params, setParams] = useSearchParams(readLocation())
  const [results, setResults] = useState({ key: null, providers: [], error: '' })
  const [filtersOpen, setFiltersOpen] = useState(false)
  const [retryCount, setRetryCount] = useState(0)
  const filters = { state: params.get('state') || '', category: params.get('category') || '', group: params.get('group') || '', area: params.get('area') || '', maxPrice: params.get('maxPrice') || '', available: params.get('available') === 'true', sort: params.get('sort') || 'recommended', query: params.get('q') || '' }
  const queryKey = params.toString()
  const requestKey = `${queryKey}|${retryCount}`
  const loading = results.key !== requestKey
  const providers = loading ? [] : results.providers
  const error = loading ? '' : results.error
  const groupCategories = serviceGroups.find((group) => group.id === filters.group)?.categories || categories

  useEffect(() => {
    let live = true
    const current = new URLSearchParams(queryKey)
    getProviders({ state: current.get('state') || '', category: current.get('category') || '', categoryGroup: current.get('group') || '', area: current.get('area') || '', maxPrice: current.get('maxPrice') || '', available: current.get('available') === 'true', sort: current.get('sort') || 'recommended', query: current.get('q') || '' })
      .then((items) => { if (live) setResults({ key: requestKey, providers: items, error: '' }) })
      .catch(() => { if (live) setResults({ key: requestKey, providers: [], error: 'Providers could not be loaded. Please try again.' }) })
    return () => { live = false }
  }, [queryKey, requestKey])

  function setFilter(key, value) {
    const next = new URLSearchParams(params)
    if (value === '' || value === false || value == null) next.delete(key)
    else next.set(key, String(value))
    if (key === 'group' && next.has('category') && !serviceGroups.find((group) => group.id === value)?.categories.includes(next.get('category'))) next.delete('category')
    setParams(next)
  }
  function clear() { const next = new URLSearchParams(); if (filters.state) next.set('state', filters.state); if (filters.area) next.set('area', filters.area); setParams(next) }
  function changeLocation(value) { const next = new URLSearchParams(params); next.delete('state'); next.delete('area'); next.delete('locationDemo'); if (value.state) next.set('state', value.state); if (value.area.trim()) next.set('area', value.area.trim()); saveLocation(value); setParams(next) }
  function submitSearch(event) { event.preventDefault(); setFilter('q', event.currentTarget.elements.keyword.value.trim()) }

  return <main className="page-shell fade-in"><header className="page-heading"><span className="eyebrow"><MapPin size={13} /> {filters.state ? `${filters.area ? `${filters.area}, ` : ''}${filters.state === 'FCT' ? 'Abuja / FCT' : filters.state}` : 'Nigeria'}</span><h1>Find a provider for what you need.</h1><p>Choose your current state and town, then compare providers serving that area. You can change your location anytime.</p></header><div className="results-layout"><aside className={`filter-panel panel ${filtersOpen ? 'show' : ''}`} aria-label="Provider filters"><div className="filter-heading"><h2><SlidersHorizontal size={16} style={{ display: 'inline', marginRight: 6 }} />Filters</h2><button className="filter-clear" type="button" onClick={clear}>Clear all</button></div><div className="filter-stack"><label className="form-field"><span className="field-label">Service group</span><select value={filters.group} onChange={(event) => setFilter('group', event.target.value)}><option value="">All service groups</option>{serviceGroups.map((group) => <option key={group.id} value={group.id}>{group.label}</option>)}</select></label><label className="form-field"><span className="field-label">Service category</span><select value={filters.category} onChange={(event) => setFilter('category', event.target.value)}><option value="">All categories</option>{groupCategories.map((category) => <option key={category}>{category}</option>)}</select></label><label className="form-field"><span className="field-label">Maximum indicative price (NGN)</span><input inputMode="numeric" type="number" min="0" placeholder="No limit" value={filters.maxPrice} onChange={(event) => setFilter('maxPrice', event.target.value)} /></label><label className="check-row"><input type="checkbox" checked={filters.available} onChange={(event) => setFilter('available', event.target.checked)} />Available today / this week</label></div></aside><section aria-label="Provider results"><LocationFields state={filters.state} area={filters.area} onChange={changeLocation} onDemoSearch={(value) => { const next = new URLSearchParams(params); next.set('state', value.state); next.set('area', value.area); next.set('locationDemo', 'true'); saveLocation(value); setParams(next); setRetryCount((count) => count + 1) }} />{params.get('locationDemo') === 'true' && <div className="notice location-demo-notice" role="status"><MapPin size={16} /><span>Phone location demo: searching sample listings in Yaba, Lagos. Your actual location was not accessed. Change the state and town to search elsewhere.</span></div>}<form className="result-search" onSubmit={submitSearch}><label className="search-control"><Search size={16} /><span className="sr-only">Search services and providers</span><input key={filters.query} name="keyword" defaultValue={filters.query} placeholder="Search a service, skill or provider" /></label><button className="button button-primary button-small" type="submit">Search</button><button className="button button-outline button-small mobile-filter-toggle" type="button" onClick={() => setFiltersOpen((open) => !open)} aria-expanded={filtersOpen}><Filter size={15} />Filters</button></form><div className="results-toolbar"><strong>{loading ? 'Loading…' : `${providers.length} ${providers.length === 1 ? 'provider' : 'providers'}`}</strong><label>Sort by <select aria-label="Sort providers" value={filters.sort} onChange={(event) => setFilter('sort', event.target.value)}><option value="recommended">Recommended</option><option value="price">Price: low to high</option><option value="rating">Highest rated</option></select></label></div>{error ? <div className="error-state" role="alert">{error} <button type="button" className="button button-outline button-small" onClick={() => setRetryCount((count) => count + 1)}>Try again</button></div> : loading ? <div className="loading-state" role="status">Loading providers…</div> : providers.length ? <div className="results-list">{providers.map((provider) => <ProviderCard key={provider.id} provider={provider} />)}</div> : <div className="empty-state"><Search size={26} /><h2>No providers match those filters</h2><p>Try another service or location. Listings are currently illustrative; some areas have no providers yet.</p><button type="button" className="button button-outline" onClick={clear}>Clear filters</button></div>}<p className="estimate-note">Prices are indicative and apply to the described service. Providers will confirm scope, availability and any additional costs before accepting a request.</p></section></div></main>
}
