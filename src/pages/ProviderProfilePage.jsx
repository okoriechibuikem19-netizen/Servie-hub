import { useEffect, useState } from 'react'
import { ArrowLeft, Clock3, MapPin, ShieldQuestion, Star } from 'lucide-react'
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom'
import { getProvider, getWorkImageUrl, releaseWorkImageUrl } from '../services/api.js'
import { formatServicePrice } from '../utils/format.js'

export default function ProviderProfilePage() {
  const { id } = useParams()
  const [searchParams] = useSearchParams()
  const location = useLocation()
  const preview = searchParams.get('preview') === '1'
  const returnTo = preview ? '/provider' : location.state?.returnTo || '/providers'
  const returnLabel = preview ? 'Back to your workspace' : 'All artisans'
  const [provider, setProvider] = useState(undefined)
  const [loadedId, setLoadedId] = useState('')
  const [workImages, setWorkImages] = useState({})
  useEffect(() => { let live = true; getProvider(id, { includeUnpublished: preview }).then((item) => { if (live) { setProvider(item); setLoadedId(id) } }); return () => { live = false } }, [id, preview])
  useEffect(() => {
    if (!provider) return undefined
    let live = true
    const urls = []
    Promise.all((provider.work || []).filter((item) => item.imageId).map(async (item) => [item.id, await getWorkImageUrl(item.imageId)]))
      .then((entries) => { if (live) { entries.forEach(([, url]) => { if (url) urls.push(url) }); setWorkImages(Object.fromEntries(entries.filter(([, url]) => url))) } })
    return () => { live = false; urls.forEach(releaseWorkImageUrl) }
  }, [provider])
  if (loadedId !== id) return <main className="page-shell"><div className="loading-state" role="status">Loading artisan…</div></main>
  if (!provider) return <main className="page-shell"><div className="empty-state"><h1>Artisan not found</h1><p>This listing may have been removed.</p><Link className="button button-primary" to="/providers">See all artisans</Link></div></main>
  const experience = provider.experienceYears || Number.parseInt(provider.experience, 10) || 0
  const areas = provider.serviceAreas?.length ? provider.serviceAreas : [provider.area]
  const work = provider.work || []
  const reviews = provider.reviews || []
  return <main className="page-shell">
    <Link className="text-link back-link" to={returnTo}><ArrowLeft size={16} aria-hidden="true" />{returnLabel}</Link>
    {preview && provider.published === false && <div className="notice" style={{ marginBottom: 16 }}><ShieldQuestion size={16} aria-hidden="true" /><span>This profile is unpublished. Customers cannot find it yet.</span></div>}
    <section className="profile-head">
      <div>
        <h1>{provider.name}{provider.isDemoAccount && <span className="demo-badge" title="Fictional artisan for demonstration">Demo listing</span>}</h1>
        <p className="profile-sub">{provider.category} based in {provider.area}{experience ? `, ${experience} years in the trade` : ''}.</p>
        <p className="tech-facts"><span><Clock3 size={15} aria-hidden="true" />{provider.availability}</span>{provider.rating != null && <span><Star size={15} aria-hidden="true" />{provider.rating.toFixed(1)} from {provider.reviewCount} reviews</span>}</p>
      </div>
      <div className="profile-action">
        {provider.published === false ? <span className="status-pill pending">Unpublished</span> : <Link className="button button-primary" to={`/book/${provider.id}`} state={{ returnTo }}>Send {provider.name.split(' ')[0]} a request</Link>}
        {provider.published !== false && <small>Free to request. Nothing is booked until they accept.</small>}
      </div>
    </section>
    <div className="profile-columns">
      <div>
        <section className="profile-section"><h2>Prices</h2>
          <div className="price-list">{provider.services.map((service) => <article className="service-row" key={service.id || service.name}><span><strong>{service.name}</strong>{service.description && <small>{service.description}</small>}{service.details && Object.values(service.details).filter(Boolean).length > 0 && <small>{Object.entries(service.details).filter(([, value]) => value).map(([key, value]) => `${detailLabel(key)}: ${value}`).join('; ')}</small>}</span><strong>{formatServicePrice(service)}</strong></article>)}</div>
          <p className="form-help" style={{ marginTop: 12 }}>Parts are extra and always quoted before any work starts.</p>
        </section>
        <section className="profile-section"><h2>About {provider.name.split(' ')[0]}</h2><p>{provider.bio || provider.introduction}</p></section>
        {work.length > 0 && <section className="profile-section"><h2>Past work</h2>{work.map((item, index) => <article className="work-item" key={item.id || item.title || index}>{workImages[item.id] && <img className="profile-work-image" src={workImages[item.id]} alt={item.caption || item.title || 'Work example'} />}<strong>{item.caption || item.title || `Work example ${index + 1}`}</strong>{item.description && <p>{item.description}</p>}</article>)}</section>}
        <section className="profile-section"><h2>Reviews</h2>{reviews.length ? reviews.map((review, index) => <article className="review" key={`${review.name}-${index}`}><p><strong>{review.name}</strong>, {review.rating} out of 5</p><p>{review.comment}</p></article>) : <p className="muted">No reviews yet. Reviews will only come from customers after a completed job.</p>}</section>
      </div>
      <aside>
        <section className="profile-section panel"><h2>Areas covered</h2><ul className="areas">{areas.map((area) => <li key={area}>{area}</li>)}</ul><p className="aside-fact" style={{ marginTop: 16 }}><MapPin size={17} aria-hidden="true" /><span>Based in {provider.area}, Lagos</span></p></section>
        <section className="profile-section"><h2>Before you book</h2><p className="muted">Describe the job and when you are free. The artisan says whether they are available. If they are, you can pay the connection fee to see each other's phone numbers and chat.</p></section>
      </aside>
    </div>
  </main>
}

function detailLabel(key) { return key.replace(/([A-Z])/g, ' $1').replace(/^./, (letter) => letter.toUpperCase()) }
