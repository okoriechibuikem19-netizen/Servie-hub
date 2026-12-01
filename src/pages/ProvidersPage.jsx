import LocationFields from '../components/LocationFields.jsx'
import { readLocation, saveLocation } from '../data/locations.js'
import { useEffect, useState } from 'react'
import { ChevronLeft, MapPin, Search, SlidersHorizontal } from 'lucide-react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import ProviderCard from '../components/ProviderCard.jsx'
import { categories, serviceGroups } from '../data/categories.js'
import { getProviders } from '../services/api.js'
import { shortServiceName } from '../utils/serviceMeta.js'


export default function ProvidersPage() {
  const [params, setParams] = useSearchParams(readLocation())
  const [results, setResults] = useState({ key: null, providers: [], error: '' })
  const [filtersOpen, setFiltersOpen] = useState(false)
  const [retryCount, setRetryCount] = useState(0)
  const navigate = useNavigate()
  const filters = { state: params.get('state') || '', category: params.get('category') || '', group: params.get('group') || '', area: params.get('area') || '', maxPrice: params.get('maxPrice') || '', available: params.get('available') === 'true', sort: params.get('sort') || 'recommended', query: params.get('q') || '' }
  const queryKey = params.toString()
  const requestKey = `${queryKey}|${retryCount}`
  const loading = results.key !== requestKey
  const providers = loading ? [] : results.providers
  const error = loading ? '' : results.error

  useEffect(() => {
    let live = true
    const current = new URLSearchParams(queryKey)
    getProviders({ state: current.get('state') || '', category: current.get('category') || '', categoryGroup: current.get('group') || '', area: current.get('area') || '', maxPrice: current.get('maxPrice') || '', available: current.get('available') === 'true', sort: current.get('sort') || 'recommended', query: current.get('q') || '' })
      .then((items) => { if (live) setResults({ key: requestKey, providers: items, error: '' }) })
      .catch(() => { if (live) setResults({ key: requestKey, providers: [], error: 'Artisans could not be loaded. Check your connection and try again.' }) })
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

  const place = filters.area || (filters.state === 'FCT' ? 'Abuja / FCT' : filters.state) || 'Lagos'
  const title = filters.category ? `${filters.category}s` : 'All artisans'

  return <main className="page-shell">
    <button type="button" className="back-link" style={{ background: 'none', border: 0, padding: 0, cursor: 'pointer' }} onClick={() => (window.history.length > 1 ? navigate(-1) : navigate('/'))}><ChevronLeft size={18} aria-hidden="true" />Back</button>
    <header className="results-head">
      <span className="location-line"><MapPin size={15} aria-hidden="true" />{place}</span>
      <h1>{title}</h1>
      <p className="results-count" role="status">{loading ? 'Loading…' : `${providers.length} ${providers.length === 1 ? 'artisan' : 'artisans'} found`}</p>
    </header>
    <div className="chip-row" role="group" aria-label="Service">
      <button type="button" className={`chip ${filters.category ? '' : 'is-active'}`} aria-pressed={!filters.category} onClick={() => setFilter('category', '')}>All</button>
      {categories.map((category) => <button type="button" key={category} className={`chip ${filters.category === category ? 'is-active' : ''}`} aria-pressed={filters.category === category} onClick={() => setFilter('category', category)}>{shortServiceName(category)}</button>)}
      <button type="button" className={`chip ${filters.available ? 'is-active' : ''}`} aria-pressed={filters.available} onClick={() => setFilter('available', !filters.available)}>Free this week</button>
      <button type="button" className="chip mobile-filter-toggle" onClick={() => setFiltersOpen((open) => !open)} aria-expanded={filtersOpen} aria-controls="artisan-filters"><SlidersHorizontal size={15} aria-hidden="true" />Area and price</button>
    </div>
    <div className="results-layout">
      <aside className={`filter-panel panel ${filtersOpen ? 'show' : ''}`} aria-label="Filters" id="artisan-filters">
        <div className="filter-heading"><h2><SlidersHorizontal size={18} aria-hidden="true" />Filters</h2><button className="filter-clear" type="button" onClick={clear}>Clear all</button></div>
        <div className="filter-stack">
          <LocationFields state={filters.state} area={filters.area} onChange={changeLocation} onDemoSearch={(value) => { const next = new URLSearchParams(params); next.set('state', value.state); next.set('area', value.area); next.set('locationDemo', 'true'); saveLocation(value); setParams(next); setRetryCount((count) => count + 1) }} />
          <label className="form-field"><span className="field-label">Most you want to pay (₦)</span><input inputMode="numeric" type="number" min="0" placeholder="No limit" value={filters.maxPrice} onChange={(event) => setFilter('maxPrice', event.target.value)} /></label>
          <label className="form-field"><span className="field-label">Sort by</span><select aria-label="Sort artisans" value={filters.sort} onChange={(event) => setFilter('sort', event.target.value)}><option value="recommended">Available soonest</option><option value="price">Price: lowest first</option><option value="rating">Highest rated</option></select></label>
        </div>
      </aside>
      <section aria-label="Artisans">
        {params.get('locationDemo') === 'true' && <div className="notice location-demo-notice" role="status"><MapPin size={16} aria-hidden="true" /><span>Location demo: showing artisans in Yaba, Lagos. Your phone&apos;s location was not used.</span></div>}
        <form className="result-search" onSubmit={submitSearch} role="search">
          <label className="search-control"><Search size={18} aria-hidden="true" /><span className="sr-only">Search artisans</span><input key={filters.query} name="keyword" defaultValue={filters.query} placeholder="Name, area, leak, socket…" /></label>
          <button className="button button-primary" type="submit">Search</button>
        </form>
        {error ? <div className="error-state" role="alert">{error} <button type="button" className="button button-outline button-small" onClick={() => setRetryCount((count) => count + 1)}>Try again</button></div>
          : loading ? <div className="loading-state" role="status">Loading artisans…</div>
          : providers.length ? <ul className="provider-list results-list">{providers.map((provider) => <ProviderCard key={provider.id} provider={provider} />)}</ul>
          : <div className="empty-state"><h2>No artisans here yet</h2><p>Try a nearby area or clear the filters.</p><button type="button" className="button button-outline" onClick={clear}>Clear filters</button></div>}
        <div className="decide-box">
          <div><h2>Can&apos;t decide?</h2><p>Post a job, free. Start with any artisan who covers your area.</p></div>
          <Link className="button button-primary" to={filters.category ? `/providers?category=${encodeURIComponent(filters.category)}&available=true` : '/providers?available=true'}>Post a job, free</Link>
        </div>
      </section>
    </div>
  </main>
}
