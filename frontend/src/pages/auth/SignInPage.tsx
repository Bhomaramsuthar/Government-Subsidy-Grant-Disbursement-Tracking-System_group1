import { useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { useAuth, type UserRole, type BackendRole } from '@/context/AuthContext'
import { Button } from '@/components/ui/Button'
import { Input } from '@/components/ui/Input'

const officerTypes = {
  FIELD_OFFICER: 'Field Officer (Coordinator)',
  FIELD_VERIFICATION_OFFICER: 'Field Verification Officer',
  DISTRICT_OFFICER: 'District Officer',
  SANCTIONING_OFFICER: 'Sanctioning Officer',
  FINANCE_OFFICER: 'Finance Officer',
} satisfies Partial<Record<BackendRole, string>>

const workspaces = {
  BENEFICIARY: { label: 'Beneficiary', setup: 'Create an account to choose your password and start applying for schemes.' },
  OFFICER: { label: 'Officer', setup: 'Open officer setup to create your local account or follow your administrator’s invitation.' },
  ADMIN: { label: 'Administrator', setup: 'Set up the first administrator account to manage SGDTS.' },
} satisfies Record<UserRole, { label: string; setup: string }>

export function SignInPage() {
  const { authenticated, isDemoDataMode, signIn } = useAuth()
  const navigate = useNavigate()
  const { state } = useLocation()
  const [workspace, setWorkspace] = useState<UserRole | undefined>(state?.workspace ?? (state?.administratorCreated ? 'ADMIN' : state?.registered ? 'BENEFICIARY' : undefined))
  const [officerType, setOfficerType] = useState<keyof typeof officerTypes | ''>('')
  const [email, setEmail] = useState<string>(state?.email ?? '')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  if (authenticated && !isDemoDataMode) return <Navigate to="/" replace />

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const password = String(new FormData(event.currentTarget).get('password') ?? '')
    setError('')
    setBusy(true)
    try {
      await signIn(email.trim(), password, workspace, workspace === 'OFFICER' && officerType ? officerType : undefined)
      navigate('/', { replace: true })
    } catch (failure) {
      const message = failure instanceof Error ? failure.message : 'Sign in failed.'
      setError(message === 'Email or password is incorrect'
        ? 'Sign-in failed. Check your account email and password, or follow the first-time access steps below.'
        : message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className="flex min-h-screen items-center justify-center bg-slate-100 p-5">
      <section className="w-full max-w-lg overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-xl shadow-slate-900/5">
        <div className="bg-slate-950 px-6 py-6 text-white sm:px-8">
          <p className="text-xs font-semibold uppercase tracking-[0.18em] text-blue-300">Government Subsidy &amp; Grant Disbursement Tracking System</p>
          <h1 className="mt-2 text-2xl font-bold">Welcome back</h1>
          <p className="mt-1 text-sm text-slate-300">Sign in to your secure SGDTS workspace.</p>
        </div>
        <div className="p-6 sm:p-8">
        <fieldset disabled={busy} className="mt-5">
          <legend className="text-sm font-semibold text-slate-700">Choose your workspace</legend>
          <div className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-3">
            {(Object.keys(workspaces) as UserRole[]).map(role => (
              <label key={role} className="flex cursor-pointer items-center gap-2 rounded-md border border-slate-300 px-3 py-2 text-sm has-[:checked]:border-blue-600 has-[:checked]:bg-blue-50">
                <input type="radio" name="workspace" checked={workspace === role}
                  onChange={() => { setWorkspace(role); setError('') }} />
                {workspaces[role].label}
              </label>
            ))}
          </div>
        </fieldset>
        {state?.accountCreated && <p role="status" className="mt-4 text-sm text-emerald-700">Account created. Sign in with your new password.</p>}
        {state?.administratorCreated && <p role="status" className="mt-4 text-sm text-emerald-700">Administrator account created. Sign in with your new password.</p>}
        {state?.registered && <p role="status" className="mt-4 text-sm text-emerald-700">Account created. Sign in with the password you just chose.</p>}
        <form onSubmit={submit} className="mt-5 space-y-4">
          {workspace === 'OFFICER' && <label className="block text-sm font-medium text-slate-700">Officer type
            <select required value={officerType} onChange={event => {
              setOfficerType(event.target.value as keyof typeof officerTypes)
              setError('')
            }} className="mt-1 block w-full rounded-md border border-slate-300 bg-white px-3 py-2">
              <option value="">Select officer type</option>
              {Object.entries(officerTypes).map(([role, label]) => <option key={role} value={role}>{label}</option>)}
            </select>
          </label>}
          <Input label="Email" type="email" autoComplete="username" required maxLength={254}
            value={email} onChange={event => setEmail(event.target.value)} />
          <Input label="Password" name="password" type="password" autoComplete="current-password" required maxLength={72} />
          {busy && <p role="status" className="text-sm text-slate-700">Connecting to your workspace. The first sign-in after inactivity can take a few minutes.</p>}
          {error && <p role="alert" className="rounded-md bg-rose-50 p-3 text-sm text-rose-800">{error}</p>}
          <Button type="submit" isLoading={busy} disabled={busy} className="w-full">Sign in</Button>
        </form>

        <div className="mt-6 space-y-2 border-t border-slate-200 pt-4 text-sm text-slate-700">
          <h2 className="font-semibold text-slate-900">First time here?</h2>
          <p>{workspace ? workspaces[workspace].setup : 'Choose your workspace above for account setup instructions.'}</p>
          {workspace === 'ADMIN' && <Link to="/staff-setup" className="inline-block text-blue-700 underline">Set up the first administrator</Link>}
          {workspace === 'OFFICER' && <Link to="/staff-setup?workspace=officer" className="inline-block text-blue-700 underline">Set up your officer account</Link>}
          {(!workspace || workspace === 'BENEFICIARY') && (
            <div className="flex flex-wrap gap-x-4 gap-y-2">
              <Link to="/register" className="text-blue-700 underline">Create a beneficiary account</Link>
              <Link to="/recover-password" className="text-blue-700 underline">Forgot your password?</Link>
            </div>
          )}
        </div>
        </div>
      </section>
    </main>
  )
}
