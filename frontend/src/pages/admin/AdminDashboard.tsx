import React from 'react'
import { useQuery } from '@tanstack/react-query'
import { schemesApi } from '@/api/schemes'
import { beneficiariesApi } from '@/api/beneficiaries'
import { applicationsApi } from '@/api/applications'
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from '@/components/ui/Card'
import { Button } from '@/components/ui/Button'
import { StatusBadge } from '@/components/common/StatusBadge'
import { formatCurrency, formatDate } from '@/lib/utils'
import { Link } from 'react-router-dom'
import {
  Layers,
  Users,
  FileSpreadsheet,
  CheckCircle2,
  Clock,
  ArrowUpRight,
  TrendingUp,
  AlertCircle,
  PlusCircle,
  ShieldCheck,
} from 'lucide-react'
import {
  ResponsiveContainer,
  BarChart,
  Bar,
  XAxis,
  YAxis,
  Tooltip,
  PieChart,
  Pie,
  Cell,
  CartesianGrid,
} from 'recharts'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { useAuth } from '@/context/AuthContext'
import { apiClient } from '@/api/client'
import type { ApiResponse } from '@/types/api'

type Metrics = {
  users: Record<string, number>
  officers: Record<string, number>
  applications: Record<string, number>
  compliance: Record<string, number>
  workload: Record<string, number>
  roles: { role: string; total: number }[]
  jurisdictions: { state: string; district: string; total: number }[]
  activity: { id: string; action: string; occurredAt: string; outcome: string }[]
}

function OperationsDashboard() {
  const metrics = useQuery({
    queryKey: ['admin-metrics'],
    queryFn: async () => (await apiClient.get<ApiResponse<Metrics>>('/api/v1/admin/operations/metrics')).data.data,
    refetchInterval: 30000,
  })
  const sections = metrics.data && [
    ['Users', metrics.data.users],
    ['Officers', { ...metrics.data.officers, unavailable: metrics.data.officers.total - metrics.data.officers.available }],
    ['Application workload', metrics.data.applications],
    ['Compliance', metrics.data.compliance],
    ['Officer workload', metrics.data.workload],
    ['Users by role', Object.fromEntries(metrics.data.roles.map(r => [r.role, r.total]))],
    ['Districts with the most active officers', Object.fromEntries(metrics.data.jurisdictions.map(r => [r.state + ' / ' + r.district, r.total]))],
  ] as const
  return <div className="space-y-5">
    <h1 className="text-2xl font-bold">Administration dashboard</h1>
    <nav aria-label="Administrator shortcuts" className="flex flex-wrap gap-4 text-sm font-medium text-blue-700">
      <Link to="/admin/applications">Applications</Link>
      <Link to="/admin/disbursements">Disbursements</Link>
      <Link to="/admin/users">Users and officers</Link>
      <Link to="/admin/jurisdictions">Jurisdictions</Link>
      <Link to="/admin/verification">Case assignments</Link>
      <Link to="/admin/compliance">Compliance</Link>
      <Link to="/admin/audit">Audit activity</Link>
    </nav>
    {metrics.isLoading && <p role="status">Loading operational metrics…</p>}
    {metrics.isError && <div className="rounded-lg border border-rose-200 bg-rose-50 p-4">
      <p role="alert" className="mb-2 text-sm text-rose-900">Could not load administration metrics. {metrics.error.message}</p>
      <Button variant="outline" onClick={() => void metrics.refetch()} disabled={metrics.isFetching}>Retry metrics</Button>
    </div>}
    <div className="grid gap-4 md:grid-cols-2">
      {sections?.map(([title, values]) => <Card key={title}><CardHeader><CardTitle>{title}</CardTitle></CardHeader>
        <CardContent>{!Object.keys(values).length && <p>No records yet.</p>}<dl className="divide-y">{Object.entries(values).map(([key, value]) => <div className="flex justify-between py-2" key={key}>
          <dt className="capitalize">{key.toLowerCase().replaceAll('_', ' ')}</dt><dd className="font-semibold">{value}</dd>
        </div>)}</dl></CardContent></Card>)}
      {metrics.data && <Card><CardHeader><CardTitle>Recent administrative actions</CardTitle></CardHeader><CardContent>
        {metrics.data.activity.length === 0 && <p>No administrative actions recorded.</p>}
        <ul className="divide-y">{metrics.data.activity.map(event => <li className="py-2 text-sm" key={event.id}>
          <p className="capitalize">{event.action.toLowerCase().replaceAll('_', ' ')} · {event.outcome.toLowerCase()}</p>
          <p className="text-slate-600">{formatDate(event.occurredAt)}</p>
        </li>)}</ul>
      </CardContent></Card>}
    </div>
  </div>
}

export const AdminDashboard: React.FC = () => {
  const { isDemoDataMode } = useAuth()
  return isDemoDataMode ? <DemoDashboard /> : <OperationsDashboard />
}

const DemoDashboard: React.FC = () => {
  const { isDemoDataMode, setIsDemoDataMode, backendOnline } = useAuth()

  // Fetch real data from backend APIs
  const { data: schemesData, isLoading: schemesLoading, isError: schemesError } = useQuery({
    queryKey: ['admin', 'schemes'],
    queryFn: () => schemesApi.listSchemes(undefined, 0, 100),
    refetchInterval: isDemoDataMode ? false : 30000,
  })

  const { data: beneficiariesData, isLoading: beneficiariesLoading, isError: beneficiariesError } = useQuery({
    queryKey: ['admin', 'beneficiaries'],
    queryFn: () => beneficiariesApi.listAll(0, 100),
    refetchInterval: isDemoDataMode ? false : 30000,
  })

  const { data: applicationsData, isLoading: applicationsLoading, isError: applicationsError } = useQuery({
    queryKey: ['admin', 'applications'],
    queryFn: () => applicationsApi.listApplications({ page: 0, size: 100 }),
    refetchInterval: isDemoDataMode ? false : 30000,
  })

  const isLoading = schemesLoading || beneficiariesLoading || applicationsLoading
  const isAnyError = schemesError || beneficiariesError || applicationsError

  // Compute metrics
  const schemes = schemesData?.content || []
  const beneficiaries = beneficiariesData?.content || []
  const applications = applicationsData?.content || []

  const activeSchemesCount = schemes.filter((s) => s.status === 'ACTIVE').length
  const totalBeneficiariesCount = beneficiariesData?.totalElements ?? beneficiaries.length
  const totalApplicationsCount = applicationsData?.totalElements ?? applications.length

  const pendingVerificationCount = applications.filter(
    (a) => a.status === 'UNDER_VERIFICATION' || a.status === 'SUBMITTED' || a.status === 'ELIGIBILITY_REVIEW'
  ).length

  const approvedApplications = applications.filter((a) => a.status === 'APPROVED')
  const totalDisbursedAmount = approvedApplications.reduce(
    (sum, a) => sum + (Number(a.requestedAmount) || 0),
    0
  )

  // Status breakdown data for Pie Chart
  const statusCounts = applications.reduce((acc, app) => {
    acc[app.status] = (acc[app.status] || 0) + 1
    return acc
  }, {} as Record<string, number>)

  const pieData = Object.keys(statusCounts).map((status) => ({
    name: status.replace(/_/g, ' '),
    value: statusCounts[status],
  }))

  const PIE_COLORS = ['#3b82f6', '#10b981', '#f59e0b', '#6366f1', '#ef4444', '#94a3b8']

  // Build the visible six month trend from the loaded application records.
  const trendData = Array.from({ length: 6 }, (_, index) => {
    const date = new Date()
    date.setDate(1)
    date.setMonth(date.getMonth() - (5 - index))
    const year = date.getFullYear()
    const month = date.getMonth()
    const inMonth = applications.filter(app => {
      const submitted = new Date(app.submittedAt || app.createdAt)
      return submitted.getFullYear() === year && submitted.getMonth() === month
    })
    return { month: date.toLocaleString('en-IN', { month: 'short' }), submitted: inMonth.length, approved: inMonth.filter(app => app.status === 'APPROVED').length }
  })

  if (isLoading) {
    return <LoadingSpinner text="Loading National DBT Dashboard telemetry..." />
  }

  return (
    <div className="space-y-6">
      <Link className="inline-block text-sm font-medium text-blue-700 underline" to="/admin/reports">View reports and analytics</Link>
      {/* Page Header */}
      <div className="flex flex-col md:flex-row md:items-center md:justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">
            National DBT Administration Dashboard
          </h1>
          <p className="text-sm text-slate-500 mt-1">
            Real-time disbursement monitoring, subsidy scheme governance, and citizen entitlement tracking.
          </p>
        </div>
        <div className="flex items-center gap-3">
          <Link to="/admin/schemes">
            <Button variant="primary" size="sm" leftIcon={<PlusCircle className="h-4 w-4" />}>
              Configure Scheme
            </Button>
          </Link>
        </div>
      </div>

      <div className="overflow-hidden rounded-xl border border-blue-100 bg-white shadow-xs" aria-label="Active scheme announcements">
        <div className="flex items-center gap-3 border-b border-blue-50 px-4 py-2"><span className="h-2 w-2 animate-pulse rounded-full bg-emerald-500"/><span className="text-[10px] font-bold uppercase tracking-widest text-blue-800">Enrollment windows</span><span className="text-xs text-slate-500">Active schemes</span></div>
        <div className="overflow-hidden py-3"><div className="flex min-w-max items-center gap-10 px-5 scheme-marquee">{[...schemes.filter(s=>s.status==='ACTIVE'),...schemes.filter(s=>s.status==='ACTIVE')].map((scheme,index)=><span key={`${scheme.id}-${index}`} className="inline-flex items-center gap-2 text-sm font-semibold text-slate-700"><span className="h-1.5 w-1.5 rounded-full bg-emerald-500"/>{scheme.name}<span className="text-xs font-normal text-emerald-700">Accepting applications</span></span>)}{schemes.filter(s=>s.status==='ACTIVE').length===0&&<span className="text-sm text-slate-500">No schemes are currently accepting applications.</span>}</div></div>
      </div>

      {/* Backend Offline / Demo Switch Banner */}
      {(isAnyError || backendOnline === false) && !isDemoDataMode && (
        <div className="p-4 bg-amber-50 border border-amber-300 rounded-xl flex flex-col md:flex-row items-start md:items-center justify-between gap-3 text-xs text-amber-950">
          <div className="flex items-start gap-3">
            <AlertCircle className="h-5 w-5 text-amber-600 shrink-0 mt-0.5" />
            <div>
              <p className="font-bold uppercase tracking-wider text-amber-900">
                Spring Boot Backend Offline (http://localhost:8080)
              </p>
              <p className="text-amber-800 mt-0.5">
                The frontend cannot reach port 8080. Start your backend with <code className="bg-amber-100 px-1.5 py-0.5 rounded font-mono font-semibold">.\mvnw.cmd spring-boot:run</code>, or switch to <strong>Demo Data Mode</strong> to explore and test all screens with local data.
              </p>
            </div>
          </div>
          <Button
            variant="secondary"
            size="sm"
            onClick={() => {
              setIsDemoDataMode(true)
              window.location.reload()
            }}
            className="whitespace-nowrap"
          >
            Enable Demo Data Mode
          </Button>
        </div>
      )}

      {/* KPI Cards Grid */}
      <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
        {/* Card 1: Active Schemes */}
        <Card className="hover:shadow-md transition-shadow">
          <CardContent className="p-5 flex items-center justify-between">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Active Schemes
              </p>
              <div className="flex items-baseline gap-2 mt-1.5">
                <span className="text-2xl font-bold text-slate-900">{activeSchemesCount}</span>
                <span className="text-xs text-slate-500">of {schemes.length} total</span>
              </div>
              <p className="text-xs text-emerald-600 font-medium mt-1 flex items-center gap-1">
                <CheckCircle2 className="h-3 w-3" /> Ready for enrollment
              </p>
            </div>
            <div className="h-12 w-12 rounded-xl bg-blue-50 text-blue-700 flex items-center justify-center">
              <Layers className="h-6 w-6" />
            </div>
          </CardContent>
        </Card>

        {/* Card 2: Registered Beneficiaries */}
        <Card className="hover:shadow-md transition-shadow">
          <CardContent className="p-5 flex items-center justify-between">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Registered Citizens
              </p>
              <div className="flex items-baseline gap-2 mt-1.5">
                <span className="text-2xl font-bold text-slate-900">
                  {totalBeneficiariesCount.toLocaleString()}
                </span>
              </div>
              <p className="text-xs text-slate-500 font-medium mt-1">
                Aadhaar-seeded profiles
              </p>
            </div>
            <div className="h-12 w-12 rounded-xl bg-emerald-50 text-emerald-700 flex items-center justify-center">
              <Users className="h-6 w-6" />
            </div>
          </CardContent>
        </Card>

        {/* Card 3: In Verification Queue */}
        <Card className="hover:shadow-md transition-shadow">
          <CardContent className="p-5 flex items-center justify-between">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Pending Verification
              </p>
              <div className="flex items-baseline gap-2 mt-1.5">
                <span className="text-2xl font-bold text-amber-600">
                  {pendingVerificationCount}
                </span>
                <span className="text-xs text-slate-500">applications</span>
              </div>
              <p className="text-xs text-amber-700 font-medium mt-1 flex items-center gap-1">
                <Clock className="h-3 w-3" /> SLA threshold: 72 hrs
              </p>
            </div>
            <div className="h-12 w-12 rounded-xl bg-amber-50 text-amber-700 flex items-center justify-center">
              <ShieldCheck className="h-6 w-6" />
            </div>
          </CardContent>
        </Card>

        {/* Card 4: Total Grants Approved */}
        <Card className="hover:shadow-md transition-shadow">
          <CardContent className="p-5 flex items-center justify-between">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Sanctioned Amount
              </p>
              <div className="flex items-baseline gap-2 mt-1.5">
                <span className="text-2xl font-bold text-slate-900">
                  {formatCurrency(totalDisbursedAmount)}
                </span>
              </div>
              <p className="text-xs text-emerald-600 font-medium mt-1 flex items-center gap-1">
                <TrendingUp className="h-3 w-3" /> {approvedApplications.length} approved cases
              </p>
            </div>
            <div className="h-12 w-12 rounded-xl bg-indigo-50 text-indigo-700 flex items-center justify-center">
              <FileSpreadsheet className="h-6 w-6" />
            </div>
          </CardContent>
        </Card>
      </div>

      {/* Analytics Charts Grid */}
      <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
        {/* Trend Bar Chart */}
        <Card className="lg:col-span-2">
          <CardHeader>
            <CardTitle>Grant Application Submissions & Approvals</CardTitle>
            <CardDescription>
              Cumulative volume trend over current fiscal cycle.
            </CardDescription>
          </CardHeader>
          <CardContent>
            <div className="h-72 w-full">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={trendData} margin={{ top: 10, right: 10, left: -20, bottom: 0 }}>
                  <CartesianGrid strokeDasharray="3 3" stroke="#f1f5f9" />
                  <XAxis dataKey="month" stroke="#94a3b8" fontSize={12} />
                  <YAxis stroke="#94a3b8" fontSize={12} />
                  <Tooltip
                    contentStyle={{ backgroundColor: '#0f172a', borderColor: '#1e293b', borderRadius: '8px', color: '#fff' }}
                    itemStyle={{ color: '#fff' }}
                  />
                  <Bar dataKey="submitted" name="Applications Submitted" fill="#3b82f6" radius={[4, 4, 0, 0]} />
                  <Bar dataKey="approved" name="Sanctioned Approvals" fill="#10b981" radius={[4, 4, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
            </div>
          </CardContent>
        </Card>

        {/* Application Status Distribution */}
        <Card>
          <CardHeader>
            <CardTitle>Status Breakdown</CardTitle>
            <CardDescription>Live application pipeline states.</CardDescription>
          </CardHeader>
          <CardContent>
            {pieData.length === 0 ? (
              <div className="h-72 flex items-center justify-center text-sm text-slate-400">
                No application telemetry available
              </div>
            ) : (
              <div className="h-72 w-full flex flex-col items-center justify-center">
                <ResponsiveContainer width="100%" height="80%">
                  <PieChart>
                    <Pie
                      data={pieData}
                      dataKey="value"
                      nameKey="name"
                      cx="50%"
                      cy="50%"
                      innerRadius={45}
                      outerRadius={75}
                      paddingAngle={4}
                    >
                      {pieData.map((_, index) => (
                        <Cell key={`cell-${index}`} fill={PIE_COLORS[index % PIE_COLORS.length]} />
                      ))}
                    </Pie>
                    <Tooltip />
                  </PieChart>
                </ResponsiveContainer>
                <div className="flex flex-wrap gap-2 justify-center mt-2 text-[11px] text-slate-600">
                  {pieData.map((entry, idx) => (
                    <span key={entry.name} className="flex items-center gap-1">
                      <span
                        className="h-2 w-2 rounded-full"
                        style={{ backgroundColor: PIE_COLORS[idx % PIE_COLORS.length] }}
                      />
                      {entry.name}: {entry.value}
                    </span>
                  ))}
                </div>
              </div>
            )}
          </CardContent>
        </Card>
      </div>

      {/* Recent Applications Feed */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between">
          <div>
            <CardTitle>Recent Grant Applications</CardTitle>
            <CardDescription>Latest submissions flowing into the verification pipeline.</CardDescription>
          </div>
          <Link to="/admin/applications">
            <Button variant="ghost" size="sm" rightIcon={<ArrowUpRight className="h-4 w-4" />}>
              View All Applications
            </Button>
          </Link>
        </CardHeader>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm text-slate-600">
              <thead className="bg-slate-50 border-y border-slate-200 text-xs font-semibold text-slate-700 uppercase tracking-wider">
                <tr>
                  <th className="px-6 py-3.5">Reference No.</th>
                  <th className="px-6 py-3.5">Scheme ID</th>
                  <th className="px-6 py-3.5">Beneficiary ID</th>
                  <th className="px-6 py-3.5">Requested Amount</th>
                  <th className="px-6 py-3.5">Status</th>
                  <th className="px-6 py-3.5">Submitted Date</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {applications.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="px-6 py-8 text-center text-slate-400">
                      No applications recorded yet.
                    </td>
                  </tr>
                ) : (
                  applications.slice(0, 5).map((app) => (
                    <tr key={app.id} className="hover:bg-slate-50/70 transition-colors">
                      <td className="px-6 py-4 font-mono font-medium text-blue-600">
                        {app.referenceNumber}
                      </td>
                      <td className="px-6 py-4 font-mono text-xs text-slate-500">
                        {app.schemeId.substring(0, 8)}...
                      </td>
                      <td className="px-6 py-4 font-mono text-xs text-slate-500">
                        {app.beneficiaryId.substring(0, 8)}...
                      </td>
                      <td className="px-6 py-4 font-semibold text-slate-800">
                        {formatCurrency(app.requestedAmount)}
                      </td>
                      <td className="px-6 py-4">
                        <StatusBadge status={app.status} />
                      </td>
                      <td className="px-6 py-4 text-xs text-slate-500">
                        {formatDate(app.submittedAt || app.createdAt)}
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>
    </div>
  )
}

