import { useState, type FormEvent } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { apiClient, getErrorMessage } from '@/api/client'
import { useAuth } from '@/context/AuthContext'
import { Button } from '@/components/ui/Button'
import { Input } from '@/components/ui/Input'
import type { ApiResponse } from '@/types/api'

const localEndpoint = '/api/v1/auth/local-setup'
const endpoint = '/api/v1/auth/administrator-setup'

export function StaffSetupPage() {
  const [params] = useSearchParams()
  const officer = params.get('workspace') === 'officer'
  const navigate = useNavigate()
  const { signIn } = useAuth()
  const workspace = officer ? 'OFFICER' : 'ADMIN'
  const local = useQuery({
    queryKey: ['local-account-setup'],
    queryFn: async () => (await apiClient.get<ApiResponse<{ administrator: boolean; officer: boolean }>>(localEndpoint)).data.data,
    retry: false,
  })
  const localForm = officer ? local.data?.officer : local.data?.administrator
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const setup = useQuery({
    queryKey: ['administrator-setup'],
    queryFn: async () => (await apiClient.get<ApiResponse<boolean>>(endpoint)).data.data,
    enabled: !officer && !local.isPending && !localForm,
    retry: false,
  })

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const { setupKey, fullName, email, password, confirmation } = Object.fromEntries(new FormData(event.currentTarget))
    if (password !== confirmation) {
      setError('The passwords must match.')
      return
    }
    setError('')
    setBusy(true)
    try {
      if (localForm) {
        await apiClient.post(localEndpoint, { workspace, fullName, email, password })
        try {
          await signIn(String(email).trim(), String(password), workspace)
          navigate('/', { replace: true })
        } catch {
          navigate('/login', { replace: true, state: { accountCreated: true, workspace, email } })
        }
        return
      }
      const { data: account } = await apiClient.post<ApiResponse<string>>(endpoint, { setupKey, password })
      try {
        await signIn(account.data, String(password), 'ADMIN')
        navigate('/', { replace: true })
      } catch {
        navigate('/login', { replace: true, state: { administratorCreated: true, email: account.data } })
      }
    } catch (failure) {
      setError(getErrorMessage(failure))
    } finally {
      setBusy(false)
    }
  }

  return <main className="min-h-screen bg-slate-100 p-5">
    <section className="mx-auto mt-8 max-w-lg space-y-4 rounded-xl border bg-white p-6 shadow-sm">
      <h1 className="text-2xl font-bold">{officer ? 'Set up your officer account' : 'Set up the first administrator'}</h1>
      {local.isPending ? <p role="status">Checking setup availability…</p> : localForm ? (
        <form onSubmit={submit} className="space-y-4">
          <Input label="Full name" name="fullName" autoComplete="name" maxLength={160} required />
          <Input label="Email" name="email" type="email" autoComplete="email" maxLength={254} required />
          <Input label="Password" name="password" type="password" autoComplete="new-password" minLength={12} maxLength={72} required />
          <Input label="Confirm password" name="confirmation" type="password" autoComplete="new-password" minLength={12} maxLength={72} required />
          {error && <p role="alert" className="text-sm text-rose-800">{error}</p>}
          <Button type="submit" isLoading={busy} disabled={busy}>Create account and open dashboard</Button>
        </form>
      ) : officer ? <ol className="list-decimal space-y-2 pl-5 text-sm text-slate-700">
        <li>Ask your administrator to create your officer account in Users and Officers.</li>
        <li>Open the invitation email to choose your password, or use the initial password your administrator provides.</li>
        <li>Once your administrator activates the account, choose Officer on the sign-in page.</li>
      </ol> : <>
        {setup.isPending && <p role="status">Checking setup availability…</p>}
        {setup.isError && <p role="alert">{getErrorMessage(setup.error)}</p>}
        {setup.data === false && <p className="text-sm text-slate-700">Setup is available when the server has a configured administrator email and setup key, and no administrator account exists. If an account already exists, use its credentials to sign in.</p>}
        {setup.data && <form onSubmit={submit} className="space-y-4">
          <p className="text-sm text-slate-700">Use the setup key from your deployment and choose a password for the configured administrator email.</p>
          <Input label="Setup key" name="setupKey" type="password" maxLength={512} required />
          <Input label="New password" name="password" type="password" autoComplete="new-password" minLength={12} maxLength={72} required />
          <Input label="Confirm password" name="confirmation" type="password" autoComplete="new-password" minLength={12} maxLength={72} required />
          {error && <p role="alert" className="text-sm text-rose-800">{error}</p>}
          <Button type="submit" isLoading={busy} disabled={busy}>Create administrator account</Button>
        </form>}
      </>}
      <Link to="/login" className="inline-block text-sm text-blue-700 underline">Back to sign in</Link>
    </section>
  </main>
}
