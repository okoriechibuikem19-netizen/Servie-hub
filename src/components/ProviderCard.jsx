import { Clock3, MapPin, Wrench } from 'lucide-react'
import { Link, useLocation } from 'react-router-dom'
import { formatStartingPrice } from '../utils/format.js'

// One technician as a row in a list (not a card): name, where they work,
// what they cover, the starting price and two clear actions.
export default function ProviderCard({ provider }) {
  const location = useLocation()
  const returnTo = `${location.pathname}${location.search}`
  const areas = provider.serviceAreas?.length ? provider.serviceAreas : [provider.area]
  const specialisms = [...new Set((provider.services || []).map((service) => service.details?.specialism).filter(Boolean))]
  const experience = provider.experienceYears || Number.parseInt(provider.experience, 10) || 0
  return <li className="tech-row">
    <div>
      <h3><Link to={`/providers/${provider.id}`} state={{ returnTo }}>{provider.name}</Link>{provider.isDemoAccount && <span className="demo-badge" title="Fictional technician for demonstration">Demo listing</span>}</h3>
      <p className="tech-facts">
        <span><MapPin size={15} aria-hidden="true" />{areas.slice(0, 3).join(', ')}{areas.length > 3 ? ` and ${areas.length - 3} more` : ''}</span>
        <span><Clock3 size={15} aria-hidden="true" />{provider.availability}</span>
        {experience > 0 && <span>{experience} years</span>}
      </p>
      {specialisms.length > 0 && <p className="tech-facts" style={{ marginTop: 4 }}><span><Wrench size={15} aria-hidden="true" />{specialisms.join(', ')}</span></p>}
    </div>
    <div className="tech-price"><span>{provider.startingPrice == null ? 'Pricing' : 'From'}</span><strong>{formatStartingPrice(provider)}</strong></div>
    <div className="tech-actions">
      <Link className="button button-primary button-small" to={`/book/${provider.id}`} state={{ returnTo }}>Book {provider.name.split(' ')[0]}</Link>
      <Link className="text-link" to={`/providers/${provider.id}`} state={{ returnTo }}>Profile<span className="sr-only"> of {provider.name}</span></Link>
    </div>
  </li>
}
