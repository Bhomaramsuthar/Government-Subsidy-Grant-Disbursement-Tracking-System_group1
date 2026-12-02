import { useState, type FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { apiClient, getErrorMessage } from '@/api/client'
import { useAuth } from '@/context/AuthContext'
import { Button } from '@/components/ui/Button'
import { Input } from '@/components/ui/Input'
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/Card'

export function PasswordChange() {
  const { signOut } = useAuth()
  const navigate = useNavigate()
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const fields = Object.fromEntries(new FormData(event.currentTarget))
    if (fields.newPassword !== fields.confirmPassword) {
      setError('The new passwords must match.')
      return
    }
    setError('')
    setBusy(true)
    try {
      await apiClient.post('/api/v1/auth/password', {
        currentPassword: fields.currentPassword,
        newPassword: fields.newPassword,
      })
      await signOut()
      navigate('/login', { replace: true })
    } catch (failure) {
      setError(getErrorMessage(failure))
    } finally {
      setBusy(false)
    }
  }

  return <Card>
    <CardHeader><CardTitle>Change password</CardTitle></CardHeader>
    <CardContent>
      <form className="max-w-md space-y-3" onSubmit={submit}>
        <Input label="Current password" name="currentPassword" type="password" autoComplete="current-password" required />
        <Input label="New password" name="newPassword" type="password" autoComplete="new-password" minLength={12} maxLength={72} required />
        <Input label="Confirm new password" name="confirmPassword" type="password" autoComplete="new-password" minLength={12} maxLength={72} required />
        {error && <p role="alert" className="text-sm text-rose-700">{error}</p>}
        <Button type="submit" isLoading={busy} disabled={busy}>Change password and sign out</Button>
      </form>
    </CardContent>
  </Card>
}
