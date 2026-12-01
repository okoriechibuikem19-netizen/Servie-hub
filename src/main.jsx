import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
// Plus Jakarta Sans, self-hosted (bundled by Vite, no Google Fonts request).
// Latin subset only, five weights of about 12 KB each.
import '@fontsource/plus-jakarta-sans/latin-400.css'
import '@fontsource/plus-jakarta-sans/latin-500.css'
import '@fontsource/plus-jakarta-sans/latin-600.css'
import '@fontsource/plus-jakarta-sans/latin-700.css'
import '@fontsource/plus-jakarta-sans/latin-800.css'
import './styles/app.css'
import App from './App.jsx'

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
