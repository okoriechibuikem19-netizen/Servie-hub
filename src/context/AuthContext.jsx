import { useCallback, useEffect, useState } from 'react'
import { loadServerSettings } from '../services/api.js'
import * as auth from '../services/auth.js'

import { AuthContext } from './authState.js'

// Provides { user, loading, error, retry, register, login, logout } to the app.
// On start it asks the server (or the mock) who is logged in; until that
// answer arrives, `loading` is true and protected pages wait instead of
// redirecting to login.
export function AuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  const bootstrap = useCallback(async () => {
    setLoading(true)
    setError('')
    try { setUser(await auth.initializeAuth()) }
    catch (problem) { setError(problem.message || 'We could not check whether you are logged in.') }
    finally { setLoading(false) }
  }, [])

  useEffect(() => {
    let live = true
    loadServerSettings() // the server's fee and whether payments are simulated
    auth.initializeAuth()
      .then((next) => { if (live) setUser(next) })
      .catch((problem) => { if (live) setError(problem.message || 'We could not check whether you are logged in.') })
      .finally(() => { if (live) setLoading(false) })
    // Keep in step with logins/logouts made elsewhere (other tabs in mock mode, or the auth service).
    const sync = () => setUser(auth.getCurrentUser())
    window.addEventListener('service-hub-auth-changed', sync)
    window.addEventListener('storage', sync)
    window.addEventListener('pageshow', sync)
    return () => { live = false; window.removeEventListener('service-hub-auth-changed', sync); window.removeEventListener('storage', sync); window.removeEventListener('pageshow', sync) }
  }, [])

  const value = {
    user,
    loading,
    error,
    retry: bootstrap,
    register: auth.register,
    login: async (values) => { const next = await auth.login(values); setUser(next); return next },
    logout: async () => { await auth.logout(); setUser(null) },
  }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
