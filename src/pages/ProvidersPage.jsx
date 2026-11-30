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
      .catch(() => { if (live) setResults({ key: requestKey, providers: [], error: 'Technicians could not be loaded. Check your connection and try again.' }) })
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

  const showCategoryFilters = categories.length > 1
  const place = filters.state ? `${filters.area ? `${filters.area}, ` : ''}${filters.state === 'FCT' ? 'Abuja / FCT' : filters.state}` : 'Lagos'

  return <main className="page-shell">
    <header className="page-heading">
      <h1>Choose a technician</h1>
      <p>Pick someone who covers your area. Every technician offers the same fixed-price solar check-up. You can change your location anytime.</p>
    </header>
    <div className="results-layout">
      <aside className={`filter-panel panel ${filtersOpen ? 'show' : ''}`} aria-label="Filters" id="technician-filters">
        <div className="filter-heading"><h2><SlidersHorizontal size={18} aria-hidden="true" />Filters</h2><button className="filter-clear" type="button" onClick={clear}>Clear all</button></div>
        <div className="filter-stack">
          <LocationFields state={filters.state} area={filters.area} onChange={changeLocation} onDemoSearch={(value) => { const next = new URLSearchParams(params); next.set('state', value.state); next.set('area', value.area); next.set('locationDemo', 'true'); saveLocation(value); setParams(next); setRetryCount((count) => count + 1) }} />
          {showCategoryFilters && <label className="form-field"><span className="field-label">Service group</span><select value={filters.group} onChange={(event) => setFilter('group', event.target.value)}><option value="">All service groups</option>{serviceGroups.map((group) => <option key={group.id} value={group.id}>{group.label}</option>)}</select></label>}
          {showCategoryFilters && <label className="form-field"><span className="field-label">Service</span><select value={filters.category} onChange={(event) => setFilter('category', event.target.value)}><option value="">All services</option>{groupCategories.map((category) => <option key={category}>{category}</option>)}</select></label>}
          <label className="form-field"><span className="field-label">Most you want to pay (₦)</span><input inputMode="numeric" type="number" min="0" placeholder="No limit" value={filters.maxPrice} onChange={(event) => setFilter('maxPrice', event.target.value)} /></label>
          <label className="check-row"><input type="checkbox" checked={filters.available} onChange={(event) => setFilter('available', event.target.checked)} />Available today or this week</label>
        </div>
      </aside>
      <section aria-label="Technicians">
        {params.get('locationDemo') === 'true' && <div className="notice location-demo-notice" role="status"><MapPin size={16} aria-hidden="true" /><span>Location demo: showing technicians in Yaba, Lagos. Your phone&apos;s location was not used. Change the area above to search elsewhere.</span></div>}
        <form className="result-search" onSubmit={submitSearch} role="search">
          <label className="search-control"><Search size={18} aria-hidden="true" /><span className="sr-only">Search technicians</span><input key={filters.query} name="keyword" defaultValue={filters.query} placeholder="Name, area, battery, inverter…" /></label>
          <button className="button button-dark button-small" type="submit">Search</button>
          <button className="button button-outline button-small mobile-filter-toggle" type="button" onClick={() => setFiltersOpen((open) => !open)} aria-expanded={filtersOpen} aria-controls="technician-filters"><Filter size={15} aria-hidden="true" />Area and filters</button>
        </form>
        <div className="results-toolbar"><strong role="status">{loading ? 'Loading…' : `${providers.length} ${providers.length === 1 ? 'technician' : 'technicians'} in ${place}`}</strong><label>Sort by <select aria-label="Sort technicians" value={filters.sort} onChange={(event) => setFilter('sort', event.target.value)}><option value="recommended">Available soonest</option><option value="price">Price: lowest first</option><option value="rating">Highest rated</option></select></label></div>
        {error ? <div className="error-state" role="alert">{error} <button type="button" className="button button-outline button-small" onClick={() => setRetryCount((count) => count + 1)}>Try again</button></div>
          : loading ? <div className="loading-state" role="status">Loading technicians…</div>
          : providers.length ? <ul className="tech-list results-list">{providers.map((provider) => <ProviderCard key={provider.id} provider={provider} />)}</ul>
          : <div className="empty-state"><h2>No technicians cover that yet</h2><p>Try a nearby area or clear the filters. We are adding technicians across Lagos.</p><button type="button" className="button button-outline" onClick={clear}>Clear filters</button></div>}
        <p className="estimate-note">The check-up price is fixed. Other services show a starting price; the technician confirms the full cost before any repair.</p>
      </section>
    </div>
  </main>
}
