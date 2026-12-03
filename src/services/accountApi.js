// Forgot / reset password and email confirmation (real API only).
// The server always answers the same to "forgot password", whether or not the
// email has an account, and every link works once for a limited time.
import { http } from './http.js'

export const forgotPassword = (email) => http.post('/auth/password-reset', { email })
export const resetPassword = (token, password) => http.post('/auth/reset-password', { token, password })
export const verifyEmail = (token) => http.post('/auth/verify-email', { token })
export const resendVerification = () => http.post('/auth/resend-verification')
