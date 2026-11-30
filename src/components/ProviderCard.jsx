import { ArrowUpRight, Clock3, MapPin, Star } from 'lucide-react'
import { Link, useLocation } from 'react-router-dom'
import { formatStartingPrice, initials } from '../utils/format.js'

export default function ProviderCard({ provider, featured = false }) {
  const colors = ['teal', 'orange', 'blue']
  const color = colors[provider.name.length % colors.length]
  const location = useLocation()
  const returnTo = `${location.pathname}${location.search}`
  const service = provider.services?.[0]
  const providerCategories = provider.categories?.length ? provider.categories.join(' · ') : provider.category
  return <article className="provider-card panel"><div className="provider-card-top"><span className={`avatar ${color}`} aria-hidden="true">{initials(provider.name)}</span><div className="provider-title"><h3>{provider.name}</h3><p>{providerCategories}</p></div>{featured && <span className="provider-featured">Service provider</span>}{provider.isDemoAccount && <span className="demo-badge" title="Fictional technician for demonstration">Demo listing</span>}</div>{service && <div className="provider-card-service"><strong>{service.name}</strong><p>{service.description || provider.bio}</p></div>}<div className="provider-meta"><span><MapPin size={14} />{provider.area}, {provider.state === 'FCT' ? 'Abuja / FCT' : provider.state || 'Lagos'}</span>{provider.rating == null ? <span className="provider-new">New on Service Hub</span> : <span><Star size={14} fill="#d57c3e" color="#d57c3e" />{provider.rating.toFixed(1)} · {provider.reviewCount} reviews</span>}<span><Clock3 size={14} />{provider.availability}</span></div><div className="provider-card-bottom"><div><span className="price-label">{provider.startingPrice == null ? 'Service pricing' : 'Indicative from'}</span><strong className="price-value">{formatStartingPrice(provider)}</strong></div><Link className="button button-outline button-small" to={`/providers/${provider.id}`} state={{ returnTo }}>View profile <ArrowUpRight size={14} /></Link></div></article>
}
