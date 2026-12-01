import { BadgeCheck, MapPin, Star } from 'lucide-react'
import { Link, useLocation } from 'react-router-dom'
import { formatStartingPrice, initials } from '../utils/format.js'
import { availabilityBadge } from '../utils/serviceMeta.js'

// One artisan as a bordered card: initials avatar, name, rating, area, jobs,
// a green availability badge and a grey "from" price badge.
export default function ProviderCard({ provider }) {
  const location = useLocation()
  const returnTo = `${location.pathname}${location.search}`
  const jobs = provider.jobsCompleted ?? 0
  const firstName = provider.name.split(' ')[0]
  return <li className="provider-card">
    <div className="provider-card-top">
      <span className="avatar" aria-hidden="true">{initials(provider.name)}</span>
      <div>
        <h3><Link to={`/providers/${provider.id}`} state={{ returnTo }}>{provider.name}</Link>{provider.isDemoAccount && <span className="demo-badge" title="Fictional artisan for demonstration">Demo</span>}</h3>
        <p className="provider-meta">
          <span>{provider.category}</span>
          {provider.rating == null ? <span className="rating">New</span> : <span className="rating"><Star size={13} aria-hidden="true" />{provider.rating.toFixed(1)}</span>}
          <span><MapPin size={13} aria-hidden="true" />{provider.area}</span>
          <span>{jobs} {jobs === 1 ? 'job' : 'jobs'}</span>
        </p>
      </div>
    </div>
    <div className="card-badges">
      {provider.availability && <span className="badge badge-green">{availabilityBadge(provider.availability)}</span>}
      <span className="badge badge-grey">{provider.startingPrice == null ? 'Quote on request' : `From ${formatStartingPrice(provider)}`}</span>
      {provider.idChecked && <span className="badge badge-green"><BadgeCheck size={13} aria-hidden="true" />ID checked</span>}
    </div>
    <div className="provider-card-actions">
      <Link className="button button-primary button-small" to={`/book/${provider.id}`} state={{ returnTo }}>Request {firstName}</Link>
      <Link className="button button-outline button-small" to={`/providers/${provider.id}`} state={{ returnTo }}>Profile<span className="sr-only"> of {provider.name}</span></Link>
    </div>
  </li>
}
