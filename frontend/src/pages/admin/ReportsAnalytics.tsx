import { useState } from 'react'
import { useQuery } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { Bar, BarChart, CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { apiClient, getErrorMessage } from '@/api/client'
import { Button } from '@/components/ui/Button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { useAuth } from '@/context/AuthContext'
import { formatCurrency } from '@/lib/utils'
import type { ApiResponse } from '@/types/api'

type Row = { key: string; label: string; metrics: Record<string, number> }
type Report = {
  generatedAt: string
  timeZone: string
  summary: Row
  schemes: Row[]
  regions: Row[]
  monthly: Row[]
  workflow: Row[]
  conversions: Row[]
  workload: Row[]
  auditActivity: Row[]
}
type Filters = { fromDate: string; toDate: string; state: string; district: string; status: string; schemeId: string[]; officerType: string; officerActive: string }
const initialFilters: Filters = { fromDate: '', toDate: '', state: '', district: '', status: '', schemeId: [], officerType: '', officerActive: '' }
const statuses = ['draft', 'submitted', 'eligibility_review', 'under_verification', 'returned_for_correction',
  'approved', 'rejected', 'ineligible', 'cancelled']
const finance = ['sanctioned', 'ready', 'pending_disbursement', 'disbursed', 'utilized', 'unutilized',
  'utilization_percentage', 'average_tranche', 'payment_batches', 'successful_payments', 'failed_payments',
  'successful_payment_amount', 'failed_payment_amount', 'utilization_pending_review', 'disbursed_without_successful_job']
const currencyKeys = new Set(['sanctioned', 'ready', 'pending_disbursement', 'disbursed', 'utilized', 'unutilized',
  'successful_payment_amount', 'failed_payment_amount', 'average_tranche', 'average_original_sanction'])
const titles: Record<string, string> = {
  ready: 'Ready to disburse', unutilized: 'Remaining unutilized', utilization_pending_review: 'Pending utilization reviews',
  sanctioned: 'Sanctioned funds', disbursed: 'Disbursed funds', utilized: 'Verified utilization',
  pending_30_days: 'Pending 30 days or more', advanced: 'Approved at stage',
}
const label = (key: string) => titles[key] ?? key.replaceAll('_', ' ').replace(/^./, char => char.toUpperCase())
const display = (key: string, amount: number) => currencyKeys.has(key) ? formatCurrency(amount)
  : new Intl.NumberFormat('en-IN', { maximumFractionDigits: 2 }).format(amount) + (key.endsWith('_percentage') ? '%' : '')
const inputClass = 'mt-1 block w-full rounded-md border border-slate-300 bg-white px-2 py-2 text-sm'
function params(filters: Filters) {
  const result = new URLSearchParams()
  for (const [key, value] of Object.entries(filters)) {
    if (Array.isArray(value)) value.forEach(item => result.append(key, item))
    else if (value) result.set(key, value)
  }
  return result
}

function Metrics({ title, row, keys }: { title: string; row: Row; keys: string[] }) {
  return <Card><CardHeader><CardTitle>{title}</CardTitle></CardHeader>
    <CardContent><dl className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
      {keys.map(key => <div key={key} className="rounded border border-slate-200 p-3">
        <dt className="text-sm text-slate-600">{label(key)}</dt>
        <dd className="mt-1 text-lg font-semibold">{display(key, row.metrics[key] ?? 0)}</dd>
      </div>)}
    </dl></CardContent>
  </Card>
}

function ReportTable({ title, rows, keys, onSelect }: {
  title: string; rows: Row[]; keys: string[]; onSelect?: (row: Row) => void
}) {
  if (!rows.length) return null
  return <Card><CardHeader><CardTitle>{title}</CardTitle></CardHeader>
    <CardContent className="overflow-x-auto"><table className="w-full text-sm">
      <caption className="sr-only">{title}</caption>
      <thead><tr className="border-b text-left">
        <th scope="col" className="p-2">Name</th>
        {keys.map(key => <th key={key} scope="col" className="p-2 text-right">{label(key)}</th>)}
      </tr></thead>
      <tbody>{rows.map(row => <tr key={row.key} className="border-b border-slate-100">
        <th scope="row" className="p-2 text-left font-medium">
          {onSelect ? <button type="button" className="text-blue-700 underline" onClick={() => onSelect(row)}>{row.label}</button> : row.label}
        </th>
        {keys.map(key => <td key={key} className="whitespace-nowrap p-2 text-right">{display(key, row.metrics[key] ?? 0)}</td>)}
      </tr>)}</tbody>
    </table></CardContent>
  </Card>
}

type DetailType = 'COMPLIANCE' | 'SANCTIONS' | 'DISBURSEMENTS'
type Details = {
  hasNext: boolean
  entries: { applicationReference: string; scheme: string; record: string; status: string; occurredAt: string; amount: number | null }[]
}

function DetailedRecords({ filters, accountId }: { filters: Filters; accountId: string }) {
  const [type, setType] = useState<DetailType>('COMPLIANCE')
  const [page, setPage] = useState(0)
  const records = useQuery({
    queryKey: ['analytics-details', accountId, filters, type, page],
    queryFn: async ({ signal }) => {
      const query = params(filters)
      query.set('type', type)
      query.set('page', String(page))
      return (await apiClient.get<ApiResponse<Details>>('/api/v1/analytics/details', { params: query, signal })).data.data
    },
  })
  return <Card><CardHeader><CardTitle>Detailed records</CardTitle></CardHeader>
    <CardContent className="space-y-3">
      <label className="block max-w-xs">Record type<select className={inputClass} value={type} onChange={event => {
        setType(event.target.value as DetailType)
        setPage(0)
      }}>
        <option value="COMPLIANCE">Compliance requirements</option>
        <option value="SANCTIONS">Sanction orders</option>
        <option value="DISBURSEMENTS">Disbursement tranches</option>
      </select></label>
      {records.isLoading && <LoadingSpinner text="Loading records…" />}
      {records.isError && <p role="alert" className="text-red-700">{getErrorMessage(records.error)}</p>}
      {records.data && (records.data.entries.length ? <div className="overflow-x-auto">
        <table className="w-full text-left text-sm">
          <caption className="sr-only">Filtered reporting records</caption>
          <thead><tr className="border-b">{['Application', 'Scheme', 'Record', 'Status',
            type === 'COMPLIANCE' ? 'Due date' : 'Recorded date', 'Amount'].map(column =>
            <th key={column} scope="col" className="p-2">{column}</th>)}</tr></thead>
          <tbody>{records.data.entries.map((entry, index) => <tr key={index} className="border-b">
            <th scope="row" className="p-2">{entry.applicationReference}</th>
            <td className="p-2">{entry.scheme}</td><td className="p-2">{entry.record}</td>
            <td className="p-2">{label(entry.status.toLowerCase())}</td>
            <td className="whitespace-nowrap p-2">{entry.occurredAt?.slice(0, 10) ?? '—'}</td>
            <td className="whitespace-nowrap p-2">{entry.amount === null ? '—' : formatCurrency(entry.amount)}</td>
          </tr>)}</tbody>
        </table>
      </div> : <p>No records match the selected filters.</p>)}
      <div className="flex items-center gap-3">
        <Button variant="outline" disabled={page === 0} onClick={() => setPage(page - 1)}>Previous</Button>
        <span>Page {page + 1}</span>
        <Button variant="outline" disabled={!records.data?.hasNext} onClick={() => setPage(page + 1)}>Next</Button>
      </div>
    </CardContent>
  </Card>
}

export function ReportsAnalytics() {
  const { sessionUser, isDemoDataMode } = useAuth()
  const role = sessionUser?.role
  const districtOfficer = role === 'DISTRICT_OFFICER'
  const auditViewer = role === 'AUDITOR' || role === 'ADMINISTRATOR'
  const [filters, setFilters] = useState(initialFilters)
  const [knownSchemes, setKnownSchemes] = useState<Row[]>([])
  const [exportError, setExportError] = useState('')
  const [exporting, setExporting] = useState(false)
  const report = useQuery({
    queryKey: ['analytics-report', sessionUser?.id, role, filters],
    enabled: !isDemoDataMode && Boolean(sessionUser),
    queryFn: async ({ signal }) => {
      const response = await apiClient.get<ApiResponse<Report>>('/api/v1/analytics/report', { params: params(filters), signal })
      return response.data.data
    },
  })
  const data = report.data
  async function download() {
    setExporting(true)
    setExportError('')
    try {
      const response = await apiClient.get<Blob>('/api/v1/analytics/report.csv', { params: params(filters), responseType: 'blob', headers: { Accept: 'text/csv, application/json' } })
      const url = URL.createObjectURL(response.data)
      const link = document.createElement('a')
      link.href = url
      link.download = 'sgdts-analytics.csv'
      link.click()
      window.setTimeout(() => URL.revokeObjectURL(url), 1000)
    } catch (error) {
      setExportError(getErrorMessage(error))
    } finally {
      setExporting(false)
    }
  }
  if (isDemoDataMode) return <p>Analytics are available in Backend Mode.</p>

  const options = [...new Map([...knownSchemes, ...data?.schemes ?? []].map(row => [row.key, row])).values()]
  const trends = data?.monthly.map(row => ({
    month: row.key.slice(0, 4) + '-' + row.key.slice(4),
    Applications: row.metrics.applications, Approved: row.metrics.approved, Rejected: row.metrics.rejected,
  }))
  const distribution = statuses.map(key => ({ status: label(key), applications: data?.summary.metrics[key] ?? 0 }))

  return <div className="space-y-5">
    <header className="flex flex-wrap items-center justify-between gap-3">
      <div><h1 className="text-2xl font-bold">Reports and analytics</h1>
        <p className="text-sm text-slate-600">Application cohorts by submission date or creation date for drafts. Amounts in INR.</p></div>
      <Button onClick={() => void download()} disabled={!data || exporting}>{exporting ? 'Exporting…' : 'Download CSV'}</Button>
    </header>
    {exportError && <p role="alert" className="text-red-700">{exportError}</p>}
    {auditViewer && <nav aria-label="Related reporting records" className="flex flex-wrap gap-4 text-sm text-blue-700">
      <Link to="/admin/compliance" className="underline">Compliance records</Link>
      <Link to="/admin/audit" className="underline">Audit activity</Link>
    </nav>}
    <Card><CardContent className="grid gap-3 pt-4 sm:grid-cols-2 lg:grid-cols-4">
      <label>From date<input className={inputClass} type="date" value={filters.fromDate} max={filters.toDate || undefined}
        onChange={e => setFilters({ ...filters, fromDate: e.target.value })} /></label>
      <label>To date<input className={inputClass} type="date" value={filters.toDate} min={filters.fromDate || undefined}
        onChange={e => setFilters({ ...filters, toDate: e.target.value })} /></label>
      <label>Application status<select className={inputClass} value={filters.status} onChange={e => setFilters({ ...filters, status: e.target.value })}>
        <option value="">All statuses</option>{statuses.map(key => <option key={key} value={key.toUpperCase()}>{label(key)}</option>)}
      </select></label>
      <label>Schemes<select className={inputClass} multiple size={3} value={filters.schemeId}
        onChange={e => {
          setKnownSchemes(options)
          setFilters({ ...filters, schemeId: Array.from(e.target.selectedOptions, option => option.value) })
        }}>{options.map(row => <option key={row.key} value={row.key}>{row.label}</option>)}</select></label>
      {!districtOfficer && <div className="flex flex-wrap items-center gap-2 sm:col-span-2">
        <button type="button" className="text-blue-700 underline" onClick={() => setFilters({ ...filters, state: '', district: '' })}>All regions</button>
        {filters.state && <button type="button" className="capitalize text-blue-700 underline"
          onClick={() => setFilters({ ...filters, district: '' })}>{filters.state}</button>}
        {filters.district && <span className="capitalize">{filters.district}</span>}
      </div>}
      <Button variant="outline" onClick={() => setFilters(initialFilters)}>Clear filters</Button>
    </CardContent></Card>
    {report.isLoading && <LoadingSpinner text="Loading analytics…" />}
    {report.isError && <div role="alert" className="space-y-2">
      <p className="text-red-700">{getErrorMessage(report.error)}</p>
      <Button variant="outline" onClick={() => void report.refetch()}>Retry</Button>
    </div>}
    {data && (data.summary.metrics.applications === 0 ? <p>No applications match the selected filters.</p> : <>
      <p className="text-sm text-slate-600">Generated {new Date(data.generatedAt).toLocaleString('en-IN', { timeZone: data.timeZone })} ({data.timeZone})</p>
      {role === 'FINANCE_OFFICER' || role === 'AUDITOR' ? <Metrics title="Financial overview" row={data.summary} keys={finance} />
        : <Metrics title={districtOfficer ? 'District workload' : role === 'SANCTIONING_OFFICER' ? 'Sanction pipeline' : 'Applications'}
          row={data.summary} keys={['applications', 'received', 'under_verification', 'awaiting_district_review',
            'awaiting_sanction', 'awaiting_finance', 'completed', 'approved', 'rejected', 'approval_percentage',
            'rejection_percentage', 'pending_30_days', 'average_processing_hours']} />}
      <div className="grid gap-4 xl:grid-cols-2">
        <Card><CardHeader><CardTitle>Monthly application cohorts</CardTitle></CardHeader><CardContent>
          <div aria-label="Monthly applications, approvals and rejections" className="h-64 min-w-0">
            <ResponsiveContainer><LineChart data={trends} accessibilityLayer><CartesianGrid strokeDasharray="3 3" />
              <XAxis dataKey="month" /><YAxis allowDecimals={false} /><Tooltip />
              <Line dataKey="Applications" stroke="#1d4ed8" /><Line dataKey="Approved" stroke="#047857" /><Line dataKey="Rejected" stroke="#b91c1c" />
            </LineChart></ResponsiveContainer>
          </div>
        </CardContent></Card>
        <Card><CardHeader><CardTitle>Application status distribution</CardTitle></CardHeader><CardContent>
          <div aria-label="Application counts by status" className="h-64 min-w-0">
            <ResponsiveContainer><BarChart data={distribution} layout="vertical" accessibilityLayer>
              <XAxis type="number" allowDecimals={false} /><YAxis type="category" dataKey="status" width={145} tick={{ fontSize: 11 }} />
              <Tooltip /><Bar dataKey="applications" name="Applications" fill="#2563eb" />
            </BarChart></ResponsiveContainer>
          </div>
        </CardContent></Card>
      </div>
      {role !== 'FINANCE_OFFICER' && role !== 'AUDITOR' && <Metrics title="Financial overview" row={data.summary} keys={finance} />}
      <ReportTable title="Scheme comparison" rows={data.schemes} keys={['applications', 'eligible', 'approved', 'rejected',
        'approval_percentage', 'rejection_percentage', 'average_processing_hours', 'sanctioned', 'average_original_sanction',
        'disbursed', 'utilized', 'unutilized', 'utilization_percentage', 'compliance_overdue']} />
      <ReportTable title={filters.state || districtOfficer ? 'District comparison' : 'State and union territory comparison'}
        rows={data.regions} keys={['received', 'approved', 'rejected', 'under_verification', 'awaiting_sanction',
          'average_processing_hours', 'sanctioned', 'disbursed', 'utilized', 'unutilized', 'compliance_overdue', 'active_flags']}
        onSelect={districtOfficer || filters.district ? undefined : row => setFilters(filters.state
          ? { ...filters, district: row.key } : { ...filters, state: row.key })} />
      <Metrics title="Compliance and reminders" row={data.summary} keys={['compliance_requirements', 'compliance_pending',
        'compliance_submitted', 'compliance_under_review', 'compliance_verified', 'compliance_rejected', 'compliance_overdue',
        'active_flags', 'severity_low', 'severity_medium', 'severity_high', 'severity_critical', 'compliance_resolution_percentage',
        'compliance_resolution_hours', 'flag_resolution_percentage', 'flag_resolution_hours', 'reminders', 'delivered_reminders', 'failed_reminders']} />
      <ReportTable title="Current workflow" rows={data.workflow.map(row => ({ ...row, label: label(row.label.toLowerCase()) }))} keys={['applications']} />
      <ReportTable title="Workflow stage outcomes" rows={data.conversions.map(row => ({ ...row, label: label(row.label.toLowerCase()) }))}
        keys={['entered', 'completed', 'advanced']} />
      {role === 'ADMINISTRATOR' && <Card><CardHeader><CardTitle>Workload filters</CardTitle></CardHeader>
        <CardContent className="grid gap-3 sm:grid-cols-2">
          <label>Officer category<select className={inputClass} value={filters.officerType}
            onChange={event => setFilters({ ...filters, officerType: event.target.value })}>
            <option value="">All categories</option>
            {['FIELD_COORDINATOR', 'FIELD_VERIFICATION', 'BLOCK_PROGRAMME', 'DISTRICT_NODAL',
              'STATE_REVIEW', 'FINANCE_SANCTION', 'GENERAL_VERIFICATION'].map(type =>
              <option key={type} value={type}>{label(type.toLowerCase())}</option>)}
          </select></label>
          <label>Officer status<select className={inputClass} value={filters.officerActive}
            onChange={event => setFilters({ ...filters, officerActive: event.target.value })}>
            <option value="">All statuses</option><option value="true">Active</option><option value="false">Inactive</option>
          </select></label>
        </CardContent>
      </Card>}
      <ReportTable title="Officer workload" rows={data.workload} keys={['assigned_cases', 'assigned_tasks', 'pending_tasks',
        'completed_tasks', 'overdue_tasks', 'average_task_hours', 'reassignments', 'escalations', 'sla_percentage']} />
      <ReportTable title="Application audit activity" rows={data.auditActivity.map(row =>
        ({ ...row, label: label(row.label.toLowerCase()) }))} keys={['events']} />
      {(auditViewer || role === 'FINANCE_OFFICER') && sessionUser && <DetailedRecords
        key={params(filters).toString()} accountId={sessionUser.id} filters={filters} />}
    </>)}
  </div>
}

