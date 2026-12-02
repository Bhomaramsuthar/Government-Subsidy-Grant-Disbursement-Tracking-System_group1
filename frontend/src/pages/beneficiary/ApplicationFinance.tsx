import { useQuery } from '@tanstack/react-query'
import { apiClient, getErrorMessage } from '@/api/client'
import type { ApiResponse } from '@/types/api'
import { Card, CardHeader, CardTitle, CardContent } from '@/components/ui/Card'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { formatCurrency, formatDate, formatDateTime } from '@/lib/utils'

interface Finance {
  sanction?: { reference: string; amount: number; issuedAt: string; validatedAt?: string }
  planStatus?: string
  sanctioned: number
  paid: number
  remaining: number
  stages: { id: string; name: string; amount: number; scheduledDate?: string; status: string; paymentStatus?: string; processedAt?: string; reference?: string }[]
  utilization: { totalDisbursed: number; totalUtilized: number; utilizationPercentage: number; pendingUtilization: number }
  submissions: { id: string; amount: number; status: string; date: string }[]
}

const label = (status: string) => status.replaceAll('_', ' ').toLowerCase()

export function ApplicationFinance({ applicationId }: { applicationId: string }) {
  const query = useQuery({
    queryKey: ['beneficiary-finance', applicationId],
    queryFn: async () => (await apiClient.get<ApiResponse<Finance>>('/api/v1/applications/' + applicationId + '/beneficiary-finance')).data.data,
  })

  return <Card id="application-finance">
    <CardHeader><CardTitle>Sanction, disbursements and utilization</CardTitle></CardHeader>
    <CardContent className="space-y-4">
      {query.isPending && <LoadingSpinner />}
      {query.isError && <p role="alert">{getErrorMessage(query.error)}</p>}
      {query.data && <>
        {query.data.sanction ? <p>Sanction order {query.data.sanction.reference}, issued {formatDateTime(query.data.sanction.issuedAt)}.
          {query.data.sanction.validatedAt && ' Finance validation completed ' + formatDateTime(query.data.sanction.validatedAt) + '.'}</p>
          : <p>No sanction order has been recorded.</p>}
        <dl className="grid gap-3 text-sm sm:grid-cols-3">
          <div><dt>Sanctioned</dt><dd className="font-semibold">{formatCurrency(query.data.sanctioned)}</dd></div>
          <div><dt>Successfully processed</dt><dd className="font-semibold">{formatCurrency(query.data.paid)}</dd></div>
          <div><dt>Remaining sanction</dt><dd className="font-semibold">{formatCurrency(query.data.remaining)}</dd></div>
        </dl>
        {query.data.planStatus ? <p>Plan status <strong>{label(query.data.planStatus)}</strong></p> : <p>No disbursement plan is available.</p>}
        {query.data.stages.length > 0 && <p className="text-sm text-slate-600">Payment processing shown here uses the SGDTS internal simulator.</p>}
        <ul className="space-y-2">{query.data.stages.map(stage => <li key={stage.id} className="rounded border p-3 text-sm">
          <p className="font-semibold">{stage.name} · {formatCurrency(stage.amount)}</p>
          <p className="capitalize">{label(stage.paymentStatus === 'FAILED' ? 'FAILED' : stage.status)}</p>
          {stage.scheduledDate && <p>Scheduled {formatDate(stage.scheduledDate)}</p>}
          {stage.processedAt && <p>Processed {formatDateTime(stage.processedAt)}</p>}
          {stage.reference && <p>Reference {stage.reference}</p>}
        </li>)}</ul>
        <h3 className="font-semibold">Fund utilization</h3>
        <p className="text-sm">{formatCurrency(query.data.utilization.totalUtilized)} reported against {formatCurrency(query.data.utilization.totalDisbursed)} disbursed
          {' · '}{query.data.utilization.utilizationPercentage}% utilized
          {' · '}{formatCurrency(query.data.utilization.pendingUtilization)} remaining</p>
        {query.data.submissions.length === 0 && <p className="text-sm">No utilization submissions recorded.</p>}
        <ul className="space-y-1 text-sm">{query.data.submissions.map(item => <li key={item.id}>
          {formatDate(item.date)} · {formatCurrency(item.amount)} · {label(item.status)}
        </li>)}</ul>
      </>}
    </CardContent>
  </Card>
}
