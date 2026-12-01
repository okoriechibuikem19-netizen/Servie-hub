import { Navigate, Outlet, useLocation } from 'react-router-dom'
import { useAuth } from '../context/authState.js'

// Protected pages. Waits for the start-up "who is logged in?" check before
// deciding, so a logged-in user who refreshes is not bounced to the login page.
export default function RequireAuth() {
  const { user, loading, error, retry } = useAuth()
  const location = useLocation()
  if (loading) return <AuthChecking />
  if (error) return <AuthCheckFailed message={error} onRetry={retry} />
  if (!user) return <Navigate to="/login" replace state={{ from: location.pathname + location.search + location.hash }} />
  return <Outlet key={user.id} />
}

export function AuthChecking() {
  return <main className="page-shell"><div className="loading-state" role="status">Checking your account…</div></main>
}

export function AuthCheckFailed({ message, onRetry }) {
  return <main className="page-shell"><div className="notice notice-error" role="alert"><span><strong>We could not check your account.</strong> {message}</span></div><p style={{ marginTop: 16 }}><button type="button" className="button button-primary" onClick={onRetry}>Try again</button></p></main>
}
