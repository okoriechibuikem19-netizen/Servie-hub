import { useEffect, useState } from 'react'
import { BadgeCheck, ChevronLeft, Clock3, MapPin, ShieldQuestion } from 'lucide-react'
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom'
import { getProvider, getProviderReviews, getWorkImageUrl, releaseWorkImageUrl } from '../services/api.js'
import { USE_MOCK } from '../services/auth.js'
import { Stars } from '../components/ReviewPanel.jsx'
import { formatServicePrice, initials } from '../utils/format.js'
import { availabilityBadge } from '../utils/serviceMeta.js'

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
  // Real API: reviews come from the server (only visible ones; rating and count are calculated there).
  const [apiReviews, setApiReviews] = useState([])
  useEffect(() => { if (!USE_MOCK) getProviderReviews(id).then(setApiReviews).catch(() => setApiReviews([])) }, [id])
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
  const reviews = USE_MOCK ? provider.reviews || [] : apiReviews.map((review) => ({ name: review.authorName, rating: review.rating, comment: review.comment, reply: review.reply }))
  const firstName = provider.name.split(' ')[0]
  const jobs = provider.jobsCompleted ?? 0
  return <main>
    <section className="profile-top">
      <div className="profile-top-inner">
        <Link className="back-link" to={returnTo}><ChevronLeft size={18} aria-hidden="true" />{returnLabel}</Link>
        {preview && provider.published === false && <div className="notice"><ShieldQuestion size={16} aria-hidden="true" /><span>This profile is unpublished. Customers cannot find it yet.</span></div>}
        <div className="profile-id">
          <span className="avatar lg" aria-hidden="true">{initials(provider.name)}</span>
          <div>
            <h1>{provider.name}{provider.isDemoAccount && <span className="demo-badge" title="Fictional artisan for demonstration">Demo listing</span>}</h1>
            <p className="profile-sub">{provider.category} · {provider.area}, Lagos</p>
            {provider.idChecked && <span className="verified-line"><BadgeCheck size={16} aria-hidden="true" />ID and guarantor checked</span>}
          </div>
        </div>
        <div className="stat-row">
          <div className="stat-box"><strong>{provider.rating == null ? 'New' : provider.rating.toFixed(1)}</strong><span>{provider.rating == null ? 'No reviews yet' : `${provider.reviewCount} review${provider.reviewCount === 1 ? '' : 's'}`}</span></div>
          <div className="stat-box"><strong>{jobs}</strong><span>{jobs === 1 ? 'job done' : 'jobs done'}</span></div>
          <div className="stat-box"><strong>{experience || '–'}</strong><span>years</span></div>
        </div>
      </div>
    </section>
    <div className="profile-body">
      <div>
        <section className="profile-section"><h2>Prices</h2>
          <div className="price-box">{provider.services.map((service) => <article className="service-row" key={service.id || service.name}><span><strong>{service.name}</strong>{service.description && <small>{service.description}</small>}</span><strong>{formatServicePrice(service)}</strong></article>)}</div>
          <p className="form-help" style={{ marginTop: 8 }}>Parts are extra. You agree the final price with {firstName}.</p>
        </section>
        <section className="profile-section"><h2>Recent work</h2>
          {work.length ? <div className="work-grid">{work.map((item, index) => <figure key={item.id || index}>{workImages[item.id] ? <img src={workImages[item.id]} alt={item.caption || item.title || 'Work example'} /> : <div className="work-placeholder" aria-hidden="true" />}<figcaption>{item.caption || item.title || `Job ${index + 1}`}</figcaption></figure>)}</div> : <p className="muted">No photos yet.</p>}
        </section>
        <section className="profile-section"><h2>Reviews</h2>
          {reviews.length ? reviews.map((review, index) => <article className="review-card" key={`${review.name}-${index}`}><p style={{ margin: 0 }}><Stars rating={review.rating} /> <strong>{review.name}</strong></p>{review.comment && <p style={{ margin: '6px 0 0' }}>{review.comment}</p>}{review.reply && <p className="review-reply"><strong>Reply from the artisan:</strong> {review.reply.text}</p>}</article>) : <p className="muted">No reviews yet. Reviews come only from customers after a finished job.</p>}
        </section>
      </div>
      <aside>
        <section className="profile-section panel"><h2>About {firstName}</h2><p className="muted">{provider.bio || provider.introduction}</p>
          <p className="aside-fact" style={{ display: 'flex', gap: 8 }}><Clock3 size={17} aria-hidden="true" />{availabilityBadge(provider.availability)}</p>
          <p className="aside-fact" style={{ display: 'flex', gap: 8, marginBottom: 12 }}><MapPin size={17} aria-hidden="true" />Covers</p>
          <ul className="areas">{areas.map((area) => <li key={area}>{area}</li>)}</ul>
        </section>
      </aside>
    </div>
    {provider.published !== false && <div className="sticky-cta"><div className="sticky-cta-inner"><Link className="button button-primary button-block" to={`/book/${provider.id}`} state={{ returnTo }}>Request {firstName}, free</Link><small>Only pay the connection fee if {firstName} is free and you want to talk.</small></div></div>}
  </main>
}

