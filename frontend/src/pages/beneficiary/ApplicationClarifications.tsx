import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { clarificationsApi } from '@/api/clarifications'
import { applicationDocumentsApi } from '@/api/applicationDocuments'
import { getErrorMessage } from '@/api/client'
import { Button } from '@/components/ui/Button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { formatDateTime } from '@/lib/utils'

export function ApplicationClarifications({ applicationId, beneficiary = false }: { applicationId: string; beneficiary?: boolean }) {
  const cache = useQueryClient()
  const queryKey = ['application-clarifications', applicationId]
  const requests = useQuery({ queryKey, queryFn: () => clarificationsApi.list(applicationId) })
  const documents = useQuery({
    queryKey: ['clarification-evidence', applicationId],
    queryFn: () => applicationDocumentsApi.list(applicationId),
    enabled: beneficiary && Boolean(requests.data?.some(request => request.status === 'AWAITING_RESPONSE')),
  })
  const response = useMutation({
    mutationFn: ({ id, body, evidence }: { id: string; body: string; evidence?: string }) =>
      clarificationsApi.respond(applicationId, id, body, evidence),
    onSuccess: () => {
      void cache.invalidateQueries({ queryKey })
      void cache.invalidateQueries({ queryKey: ['beneficiary-metrics'] })
    },
  })

  return <Card>
    <CardHeader><CardTitle>Clarification and document requests</CardTitle></CardHeader>
    <CardContent className="space-y-3">
      {requests.isPending && <LoadingSpinner />}
      {requests.isError && <p role="alert">{getErrorMessage(requests.error)}</p>}
      {documents.isError && <p role="alert">{getErrorMessage(documents.error)}</p>}
      {response.isError && <p role="alert">{getErrorMessage(response.error)}</p>}
      {response.isSuccess && <p role="status">Response submitted for review.</p>}
      {requests.data?.length === 0 && <p className="text-sm">No requests have been issued.</p>}
      {requests.data?.map(request => <article key={request.id} className="space-y-2 rounded border p-3 text-sm">
        <p className="font-semibold capitalize">{request.action.replaceAll('_', ' ').toLowerCase()}</p>
        <p className="whitespace-pre-wrap">{request.instructions}</p>
        <p className="text-slate-600">Requested {formatDateTime(request.requestedAt)}{request.dueAt && ' · Due ' + formatDateTime(request.dueAt)}</p>
        <p className="capitalize">{request.status.replaceAll('_', ' ').toLowerCase()}</p>
        {request.respondedAt && <p className="whitespace-pre-wrap"><strong>Response submitted {formatDateTime(request.respondedAt)}</strong><br />{request.response}</p>}
        {request.evidenceDocumentId && <p>Supporting evidence is linked to this response.</p>}
        {beneficiary && request.status === 'AWAITING_RESPONSE' && <form className="space-y-2" onSubmit={event => {
          event.preventDefault()
          const fields = new FormData(event.currentTarget)
          const body = String(fields.get('response')).trim()
          const evidence = String(fields.get('evidence') || '')
          if (body && window.confirm('Send this response for review?')) response.mutate({ id: request.id, body, evidence: evidence || undefined })
        }}>
          <label className="block">Your response<textarea name="response" maxLength={4000} required className="mt-1 block w-full rounded border p-2" /></label>
          <label className="block">Evidence from your application documents
            <select name="evidence" required={request.action === 'REQUEST_ADDITIONAL_DOCUMENTS'} className="mt-1 block w-full rounded border p-2">
              <option value="">Select a document</option>
              {documents.data?.filter(doc => doc.currentVersion && doc.replaceable).map(doc => <option key={doc.id} value={doc.id}>{doc.fileName}</option>)}
            </select>
          </label>
          <a href="#supporting-documents" onClick={() => void documents.refetch()} className="block text-blue-700 underline">Upload evidence in Application documents</a>
          <Button size="sm" type="submit" disabled={response.isPending}>Submit response</Button>
        </form>}
      </article>)}
    </CardContent>
  </Card>
}
