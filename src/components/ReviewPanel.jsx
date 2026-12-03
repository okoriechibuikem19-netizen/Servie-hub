import { useEffect, useRef, useState } from 'react'
import { Star } from 'lucide-react'
import { createReview, getRequestReview, replyToReview } from '../services/api.js'

/** Read-only stars, e.g. "★★★★☆". */
export function Stars({ rating }) {
  return <span className="stars" role="img" aria-label={`${rating} out of 5 stars`}>{[1, 2, 3, 4, 5].map((n) => <Star key={n} size={16} aria-hidden="true" className={n <= rating ? 'is-on' : ''} />)}</span>
}

// After the job is marked done: the customer rates it (once), the artisan may reply (once).
// Real API only; the server checks who may do what.
export default function ReviewPanel({ booking, providerMode }) {
  const [review, setReview] = useState(undefined)
  const [rating, setRating] = useState(0)
  const [comment, setComment] = useState('')
  const [reply, setReply] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const lock = useRef(false)
  useEffect(() => { getRequestReview(booking.id).then(setReview).catch(() => setReview(null)) }, [booking.id])

  async function run(operation) {
    if (lock.current) return
    lock.current = true; setBusy(true); setError('')
    try { setReview(await operation()) } catch (problem) { setError(problem.message) } finally { lock.current = false; setBusy(false) }
  }
  if (review === undefined) return null
  const errorLine = error && <p role="alert" className="small-error">{error}</p>

  if (!review) {
    if (providerMode) return <div className="review-panel"><p className="form-help">The customer can now leave a review.</p></div>
    return <form className="review-panel" onSubmit={(event) => { event.preventDefault(); run(() => createReview(booking.id, rating, comment)) }}>
      <fieldset className="star-input">
        <legend>How did the job go?</legend>
        {[1, 2, 3, 4, 5].map((n) => <label key={n} className={n <= rating ? 'is-on' : ''}>
          <input type="radio" name={`rating-${booking.id}`} value={n} checked={rating === n} onChange={() => setRating(n)} className="sr-only" />
          <Star size={28} aria-hidden="true" /><span className="sr-only">{n} star{n > 1 ? 's' : ''}</span>
        </label>)}
      </fieldset>
      <label className="form-field"><span className="field-label">Your review (optional)</span>
        <textarea value={comment} onChange={(event) => setComment(event.target.value)} maxLength={1000} placeholder="What went well? What could be better?" /></label>
      <p className="form-help">Shown on the artisan&apos;s profile with your first name and last initial. One review per job.</p>
      <button className="button button-primary button-small" disabled={busy || rating === 0}>{busy ? 'Sending…' : 'Post review'}</button>
      {errorLine}
    </form>
  }

  return <div className="review-panel">
    <p style={{ margin: 0 }}><Stars rating={review.rating} /> <strong>{providerMode ? `${review.authorName}'s review` : 'Your review'}</strong></p>
    {review.comment && <p style={{ margin: 0 }}>{review.comment}</p>}
    {review.reply ? <p className="review-reply"><strong>Artisan&apos;s reply:</strong> {review.reply.text}</p>
      : providerMode && <form onSubmit={(event) => { event.preventDefault(); run(() => replyToReview(review.id, reply)) }}>
        <label className="form-field"><span className="field-label">Reply publicly (once)</span>
          <textarea value={reply} onChange={(event) => setReply(event.target.value)} maxLength={600} required /></label>
        <button className="button button-outline button-small" disabled={busy || reply.trim().length < 2}>Post reply</button>
      </form>}
    {errorLine}
  </div>
}
