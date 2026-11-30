import { useEffect, useState } from 'react'
import { ArrowLeft, CalendarDays, Clock3, MapPin, ShieldQuestion, Star, Users } from 'lucide-react'
import { Link, useLocation, useParams, useSearchParams } from 'react-router-dom'
import { getProvider, getWorkImageUrl, releaseWorkImageUrl } from '../services/api.js'
import { categoryGroupFor } from '../data/categories.js'
import { formatServicePrice, initials } from '../utils/format.js'

export default function ProviderProfilePage() {
  const { id } = useParams()
  const [searchParams] = useSearchParams()
  const location = useLocation()
  const preview = searchParams.get('preview') === '1'
  const returnTo = preview ? '/provider' : location.state?.returnTo || '/providers'
  const returnLabel = preview ? 'Back to provider workspace' : 'Back to providers'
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
  if (loadedId !== id) return <main className="page-shell"><div className="loading-state" role="status">Loading provider profile…</div></main>
  if (!provider) return <main className="page-shell"><div className="empty-state"><Users size={28} /><h1>Provider not found</h1><p>This listing may no longer be available.</p><Link className="button button-primary" to="/providers">Browse services</Link></div></main>
  const color = provider.name.length % 2 ? 'teal' : 'orange'
  const categories = provider.categories?.length ? provider.categories : [provider.category]
  const group = categoryGroupFor(provider.category)
  const experience = provider.experienceYears || Number.parseInt(provider.experience, 10) || 0
  const unreviewedLabel = provider.isSelfListed ? 'New on Service Hub' : 'No reviews yet'
  return <main className="page-shell fade-in"><Link className="text-link" to={returnTo} style={{ marginBottom: 15 }}><ArrowLeft size={15} />{returnLabel}</Link>{preview && provider.published === false && <div className="notice" style={{ marginBottom: 14 }}><ShieldQuestion size={16} /><span>This profile is unpublished and not visible in customer search.</span></div>}<section className="profile-head panel"><div className="profile-person"><span className={`avatar ${color}`} aria-hidden="true">{initials(provider.name)}</span><div><span className="eyebrow">{group?.label || 'Local services'}</span><h1>{provider.name}{provider.isDemoAccount && <span className="demo-badge" title="Fictional technician for demonstration">Demo listing</span>}</h1><p>{categories.join(' · ')}{experience ? ` · ${experience} years in this field` : ''}</p><div className="provider-meta"><span><MapPin size={14} />{provider.area}</span>{provider.rating == null ? <span>{unreviewedLabel}</span> : <span><Star size={14} fill="#d57c3e" color="#d57c3e" />{provider.rating.toFixed(1)} · {provider.reviewCount} reviews</span>}</div></div></div><div className="profile-action">{provider.published === false ? <span className="status-pill pending">Unpublished</span> : <Link className="button button-primary" to={`/book/${provider.id}`} state={{ returnTo }}>Request a service <CalendarDays size={16} /></Link>}{provider.published !== false && <small>A request is not a confirmed service.</small>}</div></section><div className="profile-columns"><div><section className="profile-section panel"><h2>About</h2><p>{provider.bio || provider.introduction}</p></section><section className="profile-section panel"><h2>Services</h2>{provider.services.map((service) => <article className="service-row" key={service.id || service.name}><span><strong>{service.name}</strong>{service.description && <small>{service.description}</small>}{service.details && Object.values(service.details).filter(Boolean).length > 0 && <small>{Object.entries(service.details).filter(([, value]) => value).map(([key, value]) => `${detailLabel(key)}: ${value}`).join(' · ')}</small>}</span><strong>{formatServicePrice(service)}</strong></article>)}<p className="form-help" style={{ marginTop: 13 }}>Prices cover the listed service. Agree materials, additional work and final pricing with the provider.</p></section><section className="profile-section panel"><h2>Work examples</h2>{provider.work?.length ? provider.work.map((item, index) => <article className="work-item" key={item.id || item.title || index}>{workImages[item.id] && <img className="profile-work-image" src={workImages[item.id]} alt={item.caption || item.title || 'Work example'} />}<strong>{item.caption || item.title || `Work example ${index + 1}`}</strong>{item.description && <p>{item.description}</p>}</article>) : <p>No work examples added yet.</p>}</section><section className="profile-section panel"><h2>Reviews</h2>{provider.reviews?.length ? provider.reviews.map((review, index) => <article className="review" key={`${review.name}-${index}`}><div className="review-top"><span>{review.name}</span><span className="stars" aria-label={`${review.rating} out of 5 stars`}>{Array.from({ length: review.rating }, (_, star) => <Star key={star} size={12} fill="currentColor" />)}</span></div><p>{review.comment}</p></article>) : <p>{unreviewedLabel}. Feedback can be added after genuine completed services.</p>}</section></div><aside><section className="profile-section panel"><h2>Service area</h2><div className="aside-facts"><div className="aside-fact"><Clock3 size={17} /><span>{provider.availability}</span></div><div className="aside-fact"><MapPin size={17} /><span>Based in {provider.area}; serves {provider.serviceAreas?.join(', ') || provider.area}</span></div></div></section><section className="profile-section panel profile-transparency"><h2>Before you request</h2><p>Requests begin a conversation. Confirm service scope, schedule and final pricing with the provider before arranging the service.</p></section></aside></div></main>
}

function detailLabel(key) { return key.replace(/([A-Z])/g, ' $1').replace(/^./, (letter) => letter.toUpperCase()) }
