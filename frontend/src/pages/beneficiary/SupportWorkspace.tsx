import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useSearchParams } from 'react-router-dom'
import { apiClient, getErrorMessage } from '@/api/client'
import { applicationsApi } from '@/api/applications'
import { applicationDocumentsApi } from '@/api/applicationDocuments'
import { useAuth } from '@/context/AuthContext'
import { Button } from '@/components/ui/Button'
import { Input } from '@/components/ui/Input'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { formatDateTime } from '@/lib/utils'
import type { ApiResponse, PagedResponse } from '@/types/api'

interface Ticket {
  id: string; subject: string; description: string; applicationId?: string; evidenceDocumentId?: string
  openedAt: string; resolvedAt?: string; reply?: string
}

export function SupportWorkspace({ admin = false }: { admin?: boolean }) {
  const { beneficiaryId, isDemoDataMode } = useAuth()
  const [params] = useSearchParams()
  const [applicationId, setApplicationId] = useState(params.get('application') || '')
  const [page, setPage] = useState(0)
  const [openOnly, setOpenOnly] = useState(admin)
  const cache = useQueryClient()
  const [downloadError, setDownloadError] = useState('')
  const queryKey = ['support-tickets', admin, beneficiaryId, page, openOnly]
  const tickets = useQuery({
    queryKey, enabled: !isDemoDataMode,
    queryFn: async () => (await apiClient.get<ApiResponse<PagedResponse<Ticket>>>('/api/v1/support-tickets', { params: { page, openOnly } })).data.data,
  })
  const applications = useQuery({
    queryKey: ['support-applications', beneficiaryId],
    enabled: !admin && !isDemoDataMode,
    queryFn: () => applicationsApi.listApplications({ beneficiaryId, size: 100 }),
  })
  const evidence = useQuery({
    queryKey: ['application-documents', applicationId],
    enabled: !admin && !isDemoDataMode && Boolean(applicationId),
    queryFn: () => applicationDocumentsApi.list(applicationId),
  })
  const save = useMutation({
    mutationFn: ({ id, ...data }: { id?: string; subject?: string; description?: string; reply?: string; evidenceDocumentId?: string }) =>
      apiClient.post(id ? '/api/v1/support-tickets/' + id + '/resolve' : '/api/v1/support-tickets', id ? data : { ...data, applicationId: applicationId || undefined }),
    onSuccess: () => {
      setPage(0)
      void cache.invalidateQueries({ queryKey: ['support-tickets'] })
    },
  })

  if (isDemoDataMode) return <p>Sign in to use the support workspace.</p>
  const field = 'mt-1 block w-full rounded border border-slate-300 bg-white p-2 text-sm'
  return <section className="space-y-4">
    <h1 className="text-2xl font-bold">{admin ? 'Beneficiary support queue' : 'Help and grievances'}</h1>
    {admin && <label className="flex items-center gap-2"><input type="checkbox" checked={openOnly} onChange={e => { setPage(0); setOpenOnly(e.target.checked) }} /> Open tickets only</label>}
    {!admin && <form className="space-y-3 rounded-lg border bg-white p-4" onSubmit={event => {
      event.preventDefault()
      const form = event.currentTarget
      const values = new FormData(form)
      save.mutate({
        subject: String(values.get('subject')), description: String(values.get('description')),
        evidenceDocumentId: String(values.get('evidence') || '') || undefined,
      }, { onSuccess: () => { form.reset(); setApplicationId('') } })
    }}>
      <h2 className="font-semibold">Open a support ticket</h2>
      <label className="block">Related application<select className={field} value={applicationId} onChange={e => setApplicationId(e.target.value)}>
        <option value="">General support</option>
        {applicationId && !applications.data?.content.some(app => app.id === applicationId) && <option value={applicationId}>Linked application</option>}
        {applications.data?.content.map(app => <option key={app.id} value={app.id}>{app.referenceNumber}</option>)}
      </select></label>
      {applicationId && <label className="block">Supporting document<select name="evidence" className={field}>
        <option value="">No attachment</option>{evidence.data?.filter(doc => doc.currentVersion).map(doc => <option key={doc.id} value={doc.id}>{doc.fileName}</option>)}
      </select><Link to={'/beneficiary/applications/' + applicationId + '#supporting-documents'} className="text-sm text-blue-700 underline">Manage application documents</Link></label>}
      <Input label="Subject" name="subject" maxLength={160} required />
      <label className="block">Description<textarea name="description" className={field} rows={4} maxLength={4000} required /></label>
      <Button type="submit" disabled={save.isPending}>Submit support ticket</Button>
    </form>}
    {downloadError && <p role="alert">{downloadError}</p>}
    {(tickets.error || applications.error || evidence.error || save.error) && <p role="alert">{getErrorMessage(tickets.error || applications.error || evidence.error || save.error)}</p>}
    {save.isSuccess && <p role="status">{admin ? 'Reply recorded and ticket resolved.' : 'Support ticket submitted.'}</p>}
    {tickets.isPending && <LoadingSpinner />}
    {tickets.data?.content.length === 0 && <p>No support tickets found.</p>}
    {tickets.data?.content.map(ticket => <article key={ticket.id} className="space-y-2 rounded-lg border bg-white p-4 text-sm">
      <h2 className="text-base font-semibold">{ticket.subject}</h2>
      <p className="break-all text-xs text-slate-600">Reference {ticket.id}</p>
      <p>{ticket.resolvedAt ? 'Resolved' : 'Open'} · {formatDateTime(ticket.openedAt)}</p>
      <p className="whitespace-pre-wrap">{ticket.description}</p>
      {ticket.applicationId && !admin && <Link className="text-blue-700 underline" to={'/beneficiary/applications/' + ticket.applicationId}>View related application</Link>}
      {ticket.evidenceDocumentId && (admin ? <button className="text-blue-700 underline" onClick={async () => {
        setDownloadError('')
        try {
          const file = await apiClient.get<Blob>('/api/v1/support-tickets/' + ticket.id + '/evidence', { responseType: 'blob' })
          const url = URL.createObjectURL(file.data)
          const link = document.createElement('a')
          link.href = url
          link.download = 'support-evidence-' + ticket.id
          link.click()
          window.setTimeout(() => URL.revokeObjectURL(url), 60_000)
        } catch (failure) { setDownloadError(getErrorMessage(failure)) }
      }}>Download attached evidence</button> : <p>Application evidence attached</p>)}
      {ticket.reply && <p className="whitespace-pre-wrap rounded bg-slate-50 p-3"><strong>Support reply</strong><br />{ticket.reply}</p>}
      {admin && !ticket.resolvedAt && <form className="space-y-2" onSubmit={event => {
        event.preventDefault()
        const reply = String(new FormData(event.currentTarget).get('reply')).trim()
        if (reply && window.confirm('Send this reply and resolve the ticket?')) save.mutate({ id: ticket.id, reply })
      }}>
        <label className="block">Reply to the beneficiary<textarea name="reply" className={field} maxLength={4000} required /></label>
        <Button type="submit" size="sm" disabled={save.isPending}>Reply and resolve</Button>
      </form>}
    </article>)}
    {(tickets.data?.totalPages ?? 0) > 1 && <nav aria-label="Support ticket pages" className="flex items-center gap-3">
      <Button size="sm" variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
      <span>Page {page + 1} of {tickets.data?.totalPages}</span>
      <Button size="sm" variant="outline" disabled={page + 1 >= (tickets.data?.totalPages ?? 0)} onClick={() => setPage(page + 1)}>Next</Button>
    </nav>}
  </section>
}
