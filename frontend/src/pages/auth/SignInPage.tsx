import React, { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from '@/context/AuthContext'
import { Button } from '@/components/ui/Button'

export const SignInPage: React.FC = () => {
  const { signIn } = useAuth()
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const submit = async (event: React.FormEvent) => {
    event.preventDefault(); setError(''); setBusy(true)
    try { await signIn(email, password); navigate('/', { replace: true }) }
    catch (e) { setError(e instanceof Error ? e.message : 'Sign in failed') }
    finally { setBusy(false) }
  }
  return <main className="min-h-screen bg-slate-100 flex items-center justify-center p-5"><section className="w-full max-w-md rounded-xl border border-slate-200 bg-white p-7 shadow-lg"><p className="text-xs font-bold uppercase tracking-widest text-blue-700">SGDTS secure access</p><h1 className="mt-2 text-2xl font-bold text-slate-900">Sign in to your workspace</h1><p className="mt-2 text-sm text-slate-600">Use your government account. Workspace permissions follow your assigned role and officer profile.</p><form onSubmit={submit} className="mt-6 space-y-4"><label className="block text-sm font-medium text-slate-700">Official email<input type="email" autoComplete="username" required value={email} onChange={e=>setEmail(e.target.value)} className="mt-1 block w-full rounded-md border border-slate-300 px-3 py-2" /></label><label className="block text-sm font-medium text-slate-700">Password<input type="password" autoComplete="current-password" required value={password} onChange={e=>setPassword(e.target.value)} className="mt-1 block w-full rounded-md border border-slate-300 px-3 py-2" /></label>{error&&<p role="alert" className="rounded-md bg-rose-50 p-3 text-sm text-rose-800">{error}</p>}<Button type="submit" disabled={busy} className="w-full">{busy?'Signing in…':'Sign in'}</Button></form></section></main>
}
