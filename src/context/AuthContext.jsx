import { useEffect, useState } from 'react'
import * as auth from '../services/auth.js'

import { AuthContext } from './authState.js'
export function AuthProvider({ children }) {
  const [user, setUser] = useState(() => auth.getCurrentUser())
  useEffect(() => {
    const sync = () => setUser(auth.getCurrentUser())
    window.addEventListener('service-hub-auth-changed', sync)
    window.addEventListener('storage', sync)
    window.addEventListener('pageshow', sync)
    return () => { window.removeEventListener('service-hub-auth-changed', sync); window.removeEventListener('storage', sync); window.removeEventListener('pageshow', sync) }
  }, [])
  const value = {
    user,
    register: auth.register,
    login: async (values) => { const next = await auth.login(values); setUser(next); return next },
    logout: () => { auth.logout(); setUser(null) },
  }
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
