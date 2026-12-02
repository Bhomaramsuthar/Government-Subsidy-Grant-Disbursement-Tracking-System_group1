import { useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { apiClient, getErrorMessage } from '@/api/client'
import type { ApiResponse } from '@/types/api'
import { Button } from '@/components/ui/Button'
import { Input } from '@/components/ui/Input'

export function PasswordRecoveryPage() {
  const [token] = useState(() => new URLSearchParams(window.location.hash.slice(1)).get('token'))
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const available = useQuery({
    queryKey: ['password-recovery-availability'],
    queryFn: async () => (await apiClient.get<ApiResponse<boolean>>('/api/v1/auth/recovery')).data.data,
  })

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const fields = Object.fromEntries(new FormData(event.currentTarget))
    setError('')
    if (token && fields.password !== fields.confirmation) {
      setError('The passwords must match.')
      return
    }
    setBusy(true)
    try {
      const result = token
        ? await apiClient.post<ApiResponse<null>>('/api/v1/auth/recovery/reset', { token, password: fields.password })
        : await apiClient.post<ApiResponse<null>>('/api/v1/auth/recovery/request', { email: fields.email })
      if (token) window.history.replaceState(null, '', window.location.pathname)
      setMessage(result.data.message || 'Request received.')
    } catch (failure) {
      setError(getErrorMessage(failure))
    } finally {
      setBusy(false)
    }
  }

  return <main className="min-h-screen bg-slate-100 p-5">
    <section className="mx-auto max-w-md space-y-4 rounded-xl border bg-white p-6">
      <h1 className="text-2xl font-bold">{token ? 'Set your password' : 'Reset your beneficiary password'}</h1>
      {available.isPending && <p role="status">Checking recovery availability…</p>}
      {available.isError && <p role="alert">{getErrorMessage(available.error)}</p>}
      {available.data === false && <p>Online password recovery is currently unavailable.</p>}
      {message && <p role="status">{message}</p>}
      {error && <p role="alert">{error}</p>}
      {available.data && !message && <form onSubmit={submit} className="space-y-3">
        {token ? <>
          <Input label="New password" name="password" type="password" autoComplete="new-password" minLength={12} maxLength={72} required />
          <Input label="Confirm new password" name="confirmation" type="password" autoComplete="new-password" minLength={12} maxLength={72} required />
        </> : <Input label="Account email" name="email" type="email" autoComplete="email" maxLength={254} required />}
        <Button type="submit" isLoading={busy} disabled={busy}>{token ? 'Save password' : 'Send reset link'}</Button>
      </form>}
      <Link className="inline-block text-sm text-blue-700 underline" to="/login">Back to sign in</Link>
    </section>
  </main>
}
