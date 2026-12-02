import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { utilizationApi, type Utilization } from '@/api/utilization'
import { applicationDocumentsApi } from '@/api/applicationDocuments'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { Button } from '@/components/ui/Button'
import { formatCurrency } from '@/lib/utils'

export function UtilizationWorkspace({ canDecide }: { canDecide: boolean }) {
  const client = useQueryClient()
  const [search, setSearch] = useState('')
  const [applicationId, setApplicationId] = useState('')
  const [status, setStatus] = useState('')
  const [page, setPage] = useState(0)
  const [decision, setDecision] = useState<{ item: Utilization; approved: boolean }>()
  const [reason, setReason] = useState('')
  const [evidenceError, setEvidenceError] = useState('')
  const records = useQuery({
    queryKey: ['utilization-workspace', page, applicationId, status],
    queryFn: () => utilizationApi.list(page, applicationId, status),
  })
  const decide = useMutation({
    mutationFn: () => utilizationApi.decide(decision!.item.id, decision!.approved, reason.trim()),
    onSuccess: async () => {
      setDecision(undefined)
      setReason('')
      await client.invalidateQueries({ queryKey: ['utilization-workspace'] })
    },
  })

  return <Card>
    <CardHeader><CardTitle>{canDecide ? 'Fund utilization review' : 'Fund utilization history'}</CardTitle></CardHeader>
    <CardContent className="space-y-4">
      <form className="flex flex-wrap items-end gap-3" onSubmit={event => {
        event.preventDefault()
        setPage(0)
        setApplicationId(search.trim())
      }}>
        <label className="text-sm">Search by application ID
          <input className="ml-2 rounded border p-2" value={search} onChange={event => setSearch(event.target.value)}
            pattern="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}" />
        </label>
        <Button type="submit">Search</Button>
        <label className="text-sm">Status
          <select className="ml-2 rounded border p-2" value={status} onChange={event => { setStatus(event.target.value); setPage(0) }}>
            <option value="">All records</option><option value="PENDING">Pending review</option>
            <option value="VERIFIED">Approved</option><option value="REJECTED">Rejected</option>
          </select>
        </label>
      </form>
      {records.isLoading && <LoadingSpinner />}
      {records.error && <p role="alert">{records.error.message}</p>}
      {evidenceError && <p role="alert">{evidenceError}</p>}
      {decide.error && <p role="alert">{decide.error.message}</p>}
      {decide.isSuccess && <p role="status">Utilization decision recorded.</p>}
      {records.data?.content.length === 0 && <p>No utilization records match these filters.</p>}
      {records.data?.content.map(item => <section key={item.id} className="space-y-2 rounded border p-3">
        <p className="font-semibold">{item.category === 'STAGE_DISBURSEMENT' ? 'Disbursement allocation' : item.verificationStatus}</p>
        <p className="break-all text-sm">Application {item.applicationId} · Stage {item.disbursementStageId || '—'} · {item.utilizationDate}</p>
        <p className="text-sm">Disbursed {formatCurrency(item.amountDisbursed)} · Submitted {formatCurrency(item.amountUtilized)} · {Number(item.utilizationPercentage).toFixed(2)}%</p>
        {item.stageApprovedAmount != null && <p className="text-sm">
          Stage approved {formatCurrency(item.stageApprovedAmount)} · Remaining {formatCurrency(item.stageRemainingBalance ?? 0)} · {Number(item.stageApprovedPercentage).toFixed(2)}%
        </p>}
        {item.description && <p className="text-sm">{item.description}</p>}
        {item.recordedBy && <p className="text-sm">Submitted by {item.recordedBy}</p>}
        {item.reviewedBy && <p className="text-sm">Reviewed by {item.reviewedBy} · {item.reviewReason}</p>}
        {canDecide && item.evidenceDocumentId && <Button variant="outline" onClick={() => {
          setEvidenceError('')
          void applicationDocumentsApi.open(item.applicationId, item.evidenceDocumentId!, 'utilization-evidence')
            .catch((error: Error) => setEvidenceError(error.message))
        }}>Open evidence</Button>}
        {canDecide && item.category !== 'STAGE_DISBURSEMENT' && item.verificationStatus === 'PENDING' &&
          <div className="flex gap-2">
            <Button disabled={decide.isPending} onClick={() => { decide.reset(); setReason(''); setDecision({ item, approved: true }) }}>Approve</Button>
            <Button disabled={decide.isPending} variant="outline" onClick={() => { decide.reset(); setReason(''); setDecision({ item, approved: false }) }}>Reject</Button>
          </div>}
        {decision?.item.id === item.id && <form className="space-y-2" onSubmit={event => { event.preventDefault(); if (reason.trim()) decide.mutate() }}>
          <label className="block text-sm">Reason for {decision.approved ? 'approval' : 'rejection'}
            <textarea className="block w-full rounded border p-2" value={reason} onChange={event => setReason(event.target.value)} maxLength={1000} required />
          </label>
          <Button type="submit" disabled={!reason.trim() || decide.isPending}>Confirm {decision.approved ? 'approval' : 'rejection'}</Button>
          <Button type="button" variant="outline" disabled={decide.isPending} onClick={() => setDecision(undefined)}>Cancel</Button>
        </form>}
      </section>)}
      {records.data && records.data.totalPages > 1 && <div className="flex items-center gap-3">
        <Button disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
        <span>Page {page + 1} of {records.data.totalPages}</span>
        <Button disabled={page + 1 >= records.data.totalPages} onClick={() => setPage(page + 1)}>Next</Button>
      </div>}
    </CardContent>
  </Card>
}

export function BeneficiaryUtilization({ applicationId, beneficiaryId }: { applicationId: string; beneficiaryId: string }) {
  const client = useQueryClient()
  const [stage, setStage] = useState('')
  const [amount, setAmount] = useState('')
  const [date, setDate] = useState('')
  const [description, setDescription] = useState('')
  const [file, setFile] = useState<File>()
  const [evidenceInputKey, setEvidenceInputKey] = useState(0)
  const records = useQuery({
    queryKey: ['application-utilization', applicationId],
    queryFn: () => utilizationApi.application(applicationId),
  })
  const submit = useMutation({
    mutationFn: async () => {
      const evidence = file
        ? await applicationDocumentsApi.upload(applicationId, beneficiaryId, file, 'Utilization evidence', '')
        : undefined
      return utilizationApi.submit({ applicationId, disbursementStageId: stage, amountUtilized: amount,
        utilizationDate: date, description, evidenceDocumentId: evidence?.id })
    },
    onSuccess: async () => {
      setFile(undefined)
      setEvidenceInputKey(key => key + 1)
      setAmount('')
      setDescription('')
      await client.invalidateQueries({ queryKey: ['application-utilization', applicationId] })
      await client.invalidateQueries({ queryKey: ['beneficiary-finance', applicationId] })
      await client.invalidateQueries({ queryKey: ['beneficiary-metrics'] })
    },
  })
  const allocations = records.data?.filter(item => item.category === 'STAGE_DISBURSEMENT') ?? []
  return <Card>
    <CardHeader><CardTitle>Report utilization by stage</CardTitle></CardHeader>
    <CardContent className="space-y-4">
      {records.isLoading && <LoadingSpinner />}
      {records.error && <p role="alert">{records.error.message}</p>}
      {records.data?.length === 0 && <p>No disbursements have been recorded for this application.</p>}
      {allocations.map(allocation => {
        const submissions = records.data!.filter(item => item.disbursementStageId === allocation.disbursementStageId && item.id !== allocation.id)
        return <section key={allocation.id} className="rounded border p-3">
          <p className="font-semibold">Recorded allocation {formatCurrency(allocation.amountDisbursed)} on {allocation.utilizationDate}</p>
          <p>Approved {formatCurrency(allocation.stageApprovedAmount ?? 0)} · Remaining {formatCurrency(allocation.stageRemainingBalance ?? allocation.amountDisbursed)} · {Number(allocation.stageApprovedPercentage ?? 0).toFixed(2)}%</p>
          {submissions.map(item => <p key={item.id} className="mt-2 text-sm">
            {item.utilizationDate} · {formatCurrency(item.amountUtilized)} · {item.verificationStatus}{item.reviewReason && (' · ' + item.reviewReason)}
          </p>)}
        </section>
      })}
      {allocations.length > 0 && <form className="grid gap-3" onSubmit={event => { event.preventDefault(); submit.mutate() }}>
        <label>Disbursement stage
          <select className="ml-2 rounded border p-2" required value={stage} onChange={event => setStage(event.target.value)}>
            <option value="">Select a stage</option>
            {allocations.map(item => <option key={item.id} value={item.disbursementStageId}>{item.utilizationDate} · {formatCurrency(item.amountDisbursed)} · {item.disbursementStageId}</option>)}
          </select>
        </label>
        <label>Amount utilized <input className="rounded border p-2" type="number" min="0" step="0.01" required value={amount} onChange={event => setAmount(event.target.value)} /></label>
        <label>Utilization date <input className="rounded border p-2" type="date" required value={date} onChange={event => setDate(event.target.value)} /></label>
        <label>Description <textarea className="block w-full rounded border p-2" value={description} onChange={event => setDescription(event.target.value)} /></label>
        <label>Supporting document (optional)
          <input key={evidenceInputKey} type="file" className="ml-2" accept=".pdf,.jpg,.jpeg,.png,.doc,.docx,.txt"
            onChange={event => setFile(event.target.files?.[0])} />
        </label>
        <Button type="submit" disabled={submit.isPending}>Submit utilization</Button>
      </form>}
      {submit.error && <p role="alert">{submit.error.message}</p>}
      {submit.isSuccess && <p role="status">Utilization submitted for review.</p>}
    </CardContent>
  </Card>
}
