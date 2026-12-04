import { useState } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link, useLocation } from 'react-router-dom'
import { apiClient, getErrorMessage } from '@/api/client'
import { Button } from '@/components/ui/Button'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { useAuth } from '@/context/AuthContext'
import { formatDateTime } from '@/lib/utils'
import type { ApiResponse, PagedResponse } from '@/types/api'

interface Task {
  id: string
  applicationReference: string
  stage: string
  owner: string | null
  createdAt: string
  dueAt: string | null
  completedAt: string | null
  overdueMinutes: number | null
  sla: string | null
  escalationLevel: string
  escalationStatus: string | null
  escalatedAt: string | null
  acknowledgedAt: string | null
  originalAssignee: string | null
  escalatedTo: string | null
}

const title = (value: string) => value.replaceAll('_', ' ').toLowerCase()
const date = (value: string | null) => value ? formatDateTime(value) : '—'

export function OperationsMonitoring() {
  const { sessionUser, isDemoDataMode } = useAuth()
  const escalations = useLocation().pathname.endsWith('/escalations')
  const [fromDate, setFrom] = useState('')
  const [toDate, setTo] = useState('')
  const [sla, setSla] = useState('')
  const [page, setPage] = useState(0)
  const cache = useQueryClient()
  const invalidDates = Boolean(fromDate && toDate && fromDate > toDate)
  const params = { fromDate: fromDate || undefined, toDate: toDate || undefined }
  const enabled = Boolean(sessionUser) && !isDemoDataMode && !invalidDates
  const key = ['operations', sessionUser?.id]
  const summary = useQuery({
    queryKey: [...key, 'summary', params],
    queryFn: async () => (await apiClient.get<ApiResponse<Record<string, Record<string, number>>>>('/api/v1/operations', { params })).data.data,
    enabled: enabled && !escalations,
    retry: false,
    refetchInterval: 60_000,
  })
  const tasks = useQuery({
    queryKey: [...key, 'tasks', params, page, sla, escalations],
    queryFn: async () => (await apiClient.get<ApiResponse<PagedResponse<Task>>>('/api/v1/operations/tasks', {
      params: { ...params, page, escalations, sla: sla || undefined },
    })).data.data,
    enabled,
    retry: false,
    refetchInterval: 60_000,
  })
  const acknowledge = useMutation({
    mutationFn: (id: string) => apiClient.patch('/api/v1/operations/tasks/' + id + '/acknowledge'),
    onSuccess: () => cache.invalidateQueries({ queryKey: key }),
  })

  return <section className="space-y-5">
    <header className="flex flex-wrap items-center justify-between gap-3">
      <h1 className="text-2xl font-bold">{escalations ? 'Escalations' : 'Operational Monitoring'}</h1>
      <Link className="text-sm font-semibold text-blue-700 underline" to={escalations ? '/operations' : '/operations/escalations'}>
        {escalations ? 'Back to monitoring' : 'View escalations'}
      </Link>
    </header>
    <div className="flex flex-wrap gap-3">
      <label className="grid gap-1 text-sm">Applications from
        <input className="rounded border bg-white p-2" type="date" value={fromDate} onChange={e => { setFrom(e.target.value); setPage(0) }} />
      </label>
      <label className="grid gap-1 text-sm">Applications through
        <input className="rounded border bg-white p-2" type="date" value={toDate} onChange={e => { setTo(e.target.value); setPage(0) }} />
      </label>
      {!escalations && <label className="grid gap-1 text-sm">Task SLA status
        <select className="rounded border bg-white p-2" value={sla} onChange={e => { setSla(e.target.value); setPage(0) }}>
          <option value="">All statuses</option>
          {['ON_TRACK', 'DUE_SOON', 'OVERDUE', 'CRITICAL'].map(value => <option key={value} value={value}>{title(value)}</option>)}
        </select>
      </label>}
    </div>
    {isDemoDataMode && <p>Sign in to view operational records.</p>}
    {invalidDates && <p role="alert">The end date must be on or after the start date.</p>}
    {[!escalations && summary.error, tasks.error, acknowledge.error].map((error, index) =>
      error ? <p key={index} role="alert">{getErrorMessage(error)}</p> : null)}
    {enabled && !tasks.error && (escalations || !summary.error) &&
      (tasks.isPending || (!escalations && summary.isPending)) && <LoadingSpinner />}
    {!escalations && summary.data && <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
      {Object.entries(summary.data).map(([heading, counts]) => <section key={heading} className="rounded-lg border bg-white p-4">
        <h2 className="font-semibold">{heading}</h2>
        {Object.keys(counts).length === 0 && <p className="mt-2 text-sm text-slate-500">No matching records.</p>}
        <dl className="mt-2 divide-y text-sm">{Object.entries(counts).map(([label, count]) =>
          <div key={label} className="flex justify-between gap-3 py-2">
            <dt className="capitalize text-slate-700">{heading === 'Verification SLA'
              ? <button type="button" className="capitalize text-blue-700 underline" onClick={() => { setSla(label); setPage(0) }}>{title(label)}</button>
              : title(label)}</dt>
            <dd className="font-semibold tabular-nums">{count}</dd>
          </div>)}</dl>
      </section>)}
    </div>}
    {tasks.data && <div className="space-y-3">
      <h2 className="text-lg font-semibold">{escalations ? 'Escalated tasks' : 'Active workflow tasks'}</h2>
      <div className="overflow-x-auto rounded-lg border bg-white">
        <table className="w-full text-left text-sm">
          <thead className="bg-slate-100"><tr>
            {['Case', 'Stage and owner', 'Dates', escalations ? 'Escalation' : 'Service level'].map(label =>
              <th key={label} scope="col" className="p-3">{label}</th>)}
          </tr></thead>
          <tbody className="divide-y">
            {tasks.data.content.map(task => {
              const officer = sessionUser?.officerId?.toLowerCase()
              const own = Boolean(officer && task.owner?.toLowerCase() === officer)
              const canAck = officer && (own || task.escalatedTo?.toLowerCase() === officer)
              return <tr key={task.id} className="align-top">
                <td className="p-3 font-semibold">{own
                  ? <Link className="text-blue-700 underline" to={'/officer/tasks/' + task.id}>{task.applicationReference}</Link>
                  : task.applicationReference}</td>
                <td className="p-3"><p className="capitalize">{title(task.stage)}</p><p>{task.owner ?? 'Unassigned'}</p></td>
                <td className="p-3 whitespace-nowrap">
                  <p>Created {date(task.createdAt)}</p><p>Due {date(task.dueAt)}</p>
                  {task.completedAt && <p>Completed {date(task.completedAt)}</p>}
                </td>
                <td className="space-y-1 p-3">
                  <p className="font-semibold capitalize">{title((escalations ? task.escalationStatus : task.sla) ?? '—')}</p>
                  {Boolean(task.overdueMinutes) && <p>{task.overdueMinutes?.toLocaleString()} min overdue</p>}
                  {escalations && <>
                    <p className="capitalize">{title(task.escalationLevel)}</p>
                    <p>Original assignee {task.originalAssignee ?? '—'}</p>
                    <p>Supervisor {task.escalatedTo ?? '—'}</p>
                    <p>Triggered {date(task.escalatedAt)}</p>
                    {task.escalatedAt && <p>Reason: task deadline passed</p>}
                    {task.acknowledgedAt && <p>Acknowledged {date(task.acknowledgedAt)}</p>}
                    {canAck && task.escalationStatus === 'OPEN' && <Button size="sm" variant="outline"
                      disabled={acknowledge.isPending} onClick={() => acknowledge.mutate(task.id)}>Acknowledge</Button>}
                  </>}
                </td>
              </tr>
            })}
            {!tasks.data.content.length && <tr><td className="p-4 text-slate-600" colSpan={4}>No matching tasks.</td></tr>}
          </tbody>
        </table>
      </div>
      {(tasks.data.totalPages > 1 || page > 0) && <div className="flex items-center gap-3">
        <Button variant="outline" size="sm" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
        <span>Page {page + 1}</span>
        <Button variant="outline" size="sm" disabled={page + 1 >= tasks.data.totalPages} onClick={() => setPage(page + 1)}>Next</Button>
      </div>}
    </div>}
  </section>
}
