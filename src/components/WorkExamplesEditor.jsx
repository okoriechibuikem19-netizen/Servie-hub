import { useEffect, useRef, useState } from 'react'
import { ImagePlus, Trash2 } from 'lucide-react'
import { deleteWorkImage, getWorkImageUrl, releaseWorkImageUrl, saveWorkImage } from '../services/api.js'

export default function WorkExamplesEditor({ work, onChange }) {
  const [urls, setUrls] = useState({})
  const [error, setError] = useState('')
  const urlsRef = useRef(urls)
  const imageKey = work.filter((item) => item.imageId).map((item) => `${item.id}::${item.imageId}`).join('|')
  useEffect(() => { urlsRef.current = urls }, [urls])
  useEffect(() => {
    let live = true
    const imageEntries = imageKey ? imageKey.split('|').map((entry) => entry.split('::')) : []
    Promise.all(imageEntries.map(async ([id, imageId]) => [id, await getWorkImageUrl(imageId)]))
      .then((entries) => { if (live) setUrls((current) => ({ ...current, ...Object.fromEntries(entries.filter(([, url]) => url)) })) })
    return () => { live = false }
  }, [imageKey])
  useEffect(() => () => Object.values(urlsRef.current).forEach(releaseWorkImageUrl), [])

  function update(id, changes) { onChange(work.map((item) => item.id === id ? { ...item, ...changes } : item)) }
  async function addImage(id, file) {
    if (!file) return
    setError('')
    try {
      const imageId = await saveWorkImage(file)
      const imageUrl = await getWorkImageUrl(imageId)
      update(id, { imageId })
      if (imageUrl) setUrls((current) => ({ ...current, [id]: imageUrl }))
    } catch (problem) { setError(problem.message || 'This image could not be saved on this device.') }
  }
  async function remove(id) {
    const item = work.find((example) => example.id === id)
    if (item?.imageId) await deleteWorkImage(item.imageId).catch(() => {})
    if (urls[id]) releaseWorkImageUrl(urls[id])
    setUrls((current) => { const next = { ...current }; delete next[id]; return next })
    onChange(work.filter((example) => example.id !== id))
  }
  function addExample() { onChange([...work, { id: `work-${crypto.randomUUID()}`, caption: '' }]) }

  return <div className="work-editor"><div className="service-editor-head"><div><h3>Work examples</h3><p>Optional photos and captions help customers understand your work.</p></div><button type="button" className="button button-outline button-small" onClick={addExample}><ImagePlus size={15} />Add example</button></div>{error && <p className="field-error" role="alert">{error}</p>}{work.length === 0 && <div className="work-empty">No examples added yet. You can publish without photos.</div>}<div className="work-editor-grid">{work.map((example, index) => <article className="work-example-editor" key={example.id}><div className="work-preview">{urls[example.id] ? <img src={urls[example.id]} alt={example.caption || `Work example ${index + 1}`} /> : <div className="work-placeholder"><ImagePlus size={23} /><span>Optional image</span></div>}</div><label className="form-field"><span className="field-label">Caption</span><input value={example.caption ?? example.title ?? ''} onChange={(event) => update(example.id, { caption: event.target.value })} maxLength="120" placeholder="Describe this project" /></label><div className="work-example-actions"><label className="button button-outline button-small upload-label">{urls[example.id] ? 'Replace image' : 'Choose image'}<input type="file" accept="image/jpeg,image/png,image/webp" onChange={(event) => { addImage(example.id, event.target.files?.[0]); event.target.value = '' }} /></label><button type="button" className="icon-text-button" onClick={() => remove(example.id)} aria-label={`Remove work example ${index + 1}`}><Trash2 size={14} />Remove</button></div><span className="field-help">JPG, PNG or WebP · up to 5 MB</span></article>)}</div><p className="form-help">Uploads stay on this device and are stored in IndexedDB.</p></div>
}
