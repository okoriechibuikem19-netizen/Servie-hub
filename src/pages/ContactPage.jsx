import { useRef, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { TriangleAlert } from 'lucide-react'
import { submitContactMessage } from '../services/api.js'

export default function ContactPage() {
  const [params] = useSearchParams()
  const [values, setValues] = useState({ name: '', email: '', message: '', requestId: params.get('request') || '' })
  const [errors, setErrors] = useState({})
  const [busy, setBusy] = useState(false)
  const [saved, setSaved] = useState(false)
  const lock = useRef(false)
  function change(key, value) { setValues((current) => ({ ...current, [key]: value })); setErrors((current) => ({ ...current, [key]: '' })); setSaved(false) }
  async function submit(event) { event.preventDefault(); if (lock.current) return; const next = {}; if (!values.name.trim()) next.name = 'Enter your name.'; if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(values.email)) next.email = 'Enter a valid email address.'; if (values.message.trim().length < 10) next.message = 'Write at least 10 characters.'; setErrors(next); if (Object.keys(next).length) return; lock.current = true; setBusy(true); try { await submitContactMessage(values); setSaved(true) } catch (problem) { setErrors({ submit: problem.message }) } finally { lock.current = false; setBusy(false) } }
  return <main className="page-shell contact-page"><div className="contact-intro"><h1>Contact us</h1><p>A question about a check-up, a technician or a request you sent? Tell us what happened and include your request reference if you have one.</p><div className="notice"><TriangleAlert size={16} aria-hidden="true" /><span>Prototype form: your message is saved in this browser only. It is not sent to the team yet.</span></div><p style={{ marginTop: 16 }}><Link className="text-link" to="/bookings">Go to my requests</Link></p></div><form className="contact-form panel" onSubmit={submit} noValidate><h2>Send a message</h2>{[['name', 'Your name'], ['email', 'Email address'], ['requestId', 'Request reference (optional)']].map(([key, label]) => <label className="form-field" key={key}><span className="field-label">{label}</span><input name={key} value={values[key]} type={key === 'email' ? 'email' : 'text'} autoComplete={key === 'requestId' ? 'off' : key} maxLength={200} aria-invalid={Boolean(errors[key])} onChange={(event) => change(key, event.target.value)} />{errors[key] && <span className="field-error" role="alert">{errors[key]}</span>}</label>)}<label className="form-field"><span className="field-label">Your message</span><textarea name="message" value={values.message} maxLength={2000} aria-invalid={Boolean(errors.message)} onChange={(event) => change('message', event.target.value)} placeholder="The technician accepted on Monday but has not replied since." />{errors.message && <span className="field-error" role="alert">{errors.message}</span>}</label>{errors.submit && <p className="small-error" role="alert">{errors.submit}</p>}{saved && <div className="notice" role="status">Message saved in this browser. It has not been sent to the team.</div>}<button className="button button-primary" disabled={busy}>{busy ? 'Saving…' : 'Save message'}</button></form></main>
}
