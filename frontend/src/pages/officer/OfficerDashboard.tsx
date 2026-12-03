import React from 'react'
import { Link } from 'react-router-dom'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { verificationApi } from '@/api/verification'
import { officerWorkspaceApi } from '@/api/officerWorkspace'
import { useAuth } from '@/context/AuthContext'
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from '@/components/ui/Card'
import { Button } from '@/components/ui/Button'
import { StatusBadge } from '@/components/common/StatusBadge'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { formatDate } from '@/lib/utils'
import {
  ListTodo,
  CheckCircle2,
  Clock,
  ShieldAlert,
  ArrowRight,
  ShieldCheck,
  UserCheck,
  FileCheck,
} from 'lucide-react'

export const OfficerDashboard: React.FC = () => {
  const queryClient=useQueryClient()
  const { officerId, sessionUser, isDemoDataMode } = useAuth()
  const role=sessionUser?.role
  const assignment = role==='FIELD_OFFICER' ? 'Field Officer / Coordinator'
    : role==='FIELD_VERIFICATION_OFFICER' ? 'Field Verification Officer'
    : role==='DISTRICT_OFFICER' ? 'District Officer'
    : role==='SANCTIONING_OFFICER' ? 'Sanctioning Authority'
    : role==='FINANCE_OFFICER' ? 'Finance Officer'
    : officerId.includes('FIELD') ? 'Field Verification Officer'
    : officerId.includes('BLOCK') ? 'Block Programme Officer'
    : officerId.includes('DISTRICT') ? 'District Nodal Officer'
    : officerId.includes('STATE') ? 'State Review Officer'
    : officerId.includes('FINANCE') ? 'Finance Sanction Officer'
    : 'Verification Officer'
  const responsibility = role==='FIELD_OFFICER' ? 'Coordinate assigned district cases, route field work to authorized verification officers, and monitor deadlines.'
    : role==='FIELD_VERIFICATION_OFFICER' ? 'Review assigned beneficiary evidence, record field visits and checklist findings, then submit a traceable report.'
    : role==='DISTRICT_OFFICER' ? 'Review field verification reports within your assigned queue and record a reasoned recommendation.'
    : role==='SANCTIONING_OFFICER' ? 'Review district recommendations and record sanction authority decisions.'
    : role==='FINANCE_OFFICER' ? 'Review authorized finance stage records and control downstream disbursement processing.'
    : officerId.includes('FIELD') ? 'Conduct field visits, record verification findings, and return evidence with clear remarks.'
    : officerId.includes('BLOCK') ? 'Review block-level records, confirm local eligibility conditions, and route complete cases onward.'
    : officerId.includes('DISTRICT') ? 'Review district verification outcomes, resolve exceptions, and record the district determination.'
    : officerId.includes('STATE') ? 'Review escalated cases, apply scheme policy consistently, and record state-level decisions.'
    : officerId.includes('FINANCE') ? 'Review sanction and tranche controls, validate payable records, and monitor payment batch readiness.'
    : 'Review assigned applications, validate supporting records, and record the formal determination.'

  const taskQuery = useQuery({
    queryKey: ['officer-dashboard-tasks', officerId],
    queryFn: () => verificationApi.getPendingTasks(officerId, 0, 10), refetchInterval: 30000,
  })
  const metricsQuery=useQuery({queryKey:['officer-dashboard-metrics',officerId,role],queryFn:officerWorkspaceApi.dashboard,enabled:!isDemoDataMode,refetchInterval:30000})
  const inboxQuery=useQuery({queryKey:['officer-notifications'],queryFn:officerWorkspaceApi.inbox,enabled:!isDemoDataMode,refetchInterval:30000})

  const tasks = taskQuery.data?.content || []
  const totalPending = taskQuery.data?.totalElements ?? tasks.length

  if (taskQuery.isLoading) {
    return <LoadingSpinner text="Loading officer workflow dashboard..." />
  }

  return (
    <div className="space-y-6">
      {!isDemoDataMode && (role === 'DISTRICT_OFFICER' || role === 'SANCTIONING_OFFICER' || role === 'FINANCE_OFFICER') &&
        <Link className="inline-block text-sm font-medium text-blue-700 underline" to="/officer/reports">View reports and analytics</Link>}
      {/* Officer Hero Banner */}
      <div className="bg-slate-900 text-white rounded-xl p-6 sm:p-8 shadow-sm flex flex-col md:flex-row md:items-center justify-between gap-6">
        <div>
          <div className="flex items-center gap-2">
            <span className="text-xs font-semibold uppercase tracking-wider text-amber-400 bg-amber-950/80 px-2.5 py-1 rounded border border-amber-800/80">
              {assignment}
            </span>
            <span className="text-xs font-mono text-slate-400">ID: {officerId}</span>
          </div>
          <h1 className="text-2xl sm:text-3xl font-extrabold tracking-tight mt-3">
            {assignment} Workspace
          </h1>
          <p className="text-slate-300 text-sm mt-2 max-w-xl leading-relaxed">
            {responsibility}
          </p>
        </div>

        <Link to="/officer/tasks">
          <Button
            variant="secondary"
            size="lg"
            rightIcon={<ArrowRight className="h-4 w-4" />}
            className="whitespace-nowrap"
          >
            Open Task Queue{taskQuery.isError ? '' : ` (${totalPending})`}
          </Button>
        </Link>
      </div>

      {(taskQuery.isError || metricsQuery.isError) && (
        <div className="rounded-lg border border-amber-200 bg-amber-50 p-4">
          <p role="status" className="mb-2 text-sm text-amber-950">
            {taskQuery.isError
              ? 'Your dashboard is open, but the task summary could not be refreshed. You can still open your task queue.'
              : 'Your dashboard is open. Some summary counts are temporarily unavailable.'}
          </p>
          <Button variant="outline" onClick={() => {
            if (taskQuery.isError) void taskQuery.refetch()
            if (metricsQuery.isError) void metricsQuery.refetch()
          }}>Retry dashboard data</Button>
        </div>
      )}

      {/* KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
        <Card>
          <CardContent className="p-5 flex items-center justify-between">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                Pending My Review
              </p>
              <div className="text-2xl font-bold text-amber-600 mt-1">
                {metricsQuery.data?.pendingTasks ?? (taskQuery.isError ? 'Unavailable' : totalPending)}
              </div>
              <p className="text-xs text-slate-500 mt-1">Awaiting determination</p>
            </div>
            <div className="h-12 w-12 rounded-xl bg-amber-50 text-amber-700 flex items-center justify-center">
              <Clock className="h-6 w-6" />
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-5 flex items-center justify-between">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                {isDemoDataMode?'SLA Standard':'Overdue assigned tasks'}
              </p>
              <div className="text-2xl font-bold text-emerald-600 mt-1">
                {isDemoDataMode?'72 Hours':metricsQuery.data?.overdueTasks ?? '—'}
              </div>
              <p className="text-xs text-slate-500 font-medium mt-1">{isDemoDataMode?'Automatic escalation policy':'Past due deadlines'}</p>
            </div>
            <div className="h-12 w-12 rounded-xl bg-emerald-50 text-emerald-700 flex items-center justify-center">
              <ShieldCheck className="h-6 w-6" />
            </div>
          </CardContent>
        </Card>

        <Card>
          <CardContent className="p-5 flex items-center justify-between">
            <div>
              <p className="text-xs font-semibold uppercase tracking-wider text-slate-500">
                {isDemoDataMode?'Separation of Duties':'Completed work'}
              </p>
              <div className="text-sm font-bold text-slate-900 mt-1">
                {isDemoDataMode?'Enforced by Rule Engine':metricsQuery.data?.completedTasks ?? '—'}
              </div>
              <p className="text-xs text-slate-500 mt-1">{isDemoDataMode?'Multi-officer verification':`Mean turnaround ${metricsQuery.data?.averageTurnaroundHours?.toFixed(1) ?? '—'} hours`}</p>
            </div>
            <div className="h-12 w-12 rounded-xl bg-blue-50 text-blue-700 flex items-center justify-center">
              <UserCheck className="h-6 w-6" />
            </div>
          </CardContent>
        </Card>
      </div>

      {/* Immediate Tasks Queue Preview */}
      <Card>
        <CardHeader className="flex flex-row items-center justify-between">
          <div>
            <CardTitle>Top Priority Verification Tasks</CardTitle>
            <CardDescription>Grant claims requiring your immediate determination.</CardDescription>
          </div>
          <Link to="/officer/tasks">
            <Button variant="ghost" size="sm">
              View All ({totalPending})
            </Button>
          </Link>
        </CardHeader>
        <CardContent className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full text-left text-sm text-slate-600">
              <thead className="bg-slate-50 border-y border-slate-200 text-xs font-semibold text-slate-700 uppercase tracking-wider">
                <tr>
                  <th className="px-6 py-3.5">Task ID</th>
                  <th className="px-6 py-3.5">Target Application</th>
                  <th className="px-6 py-3.5">Stage</th>
                  <th className="px-6 py-3.5">Status</th>
                  <th className="px-6 py-3.5">Due SLA</th>
                  <th className="px-6 py-3.5 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {tasks.length === 0 ? (
                  <tr>
                    <td colSpan={6} className="px-6 py-8 text-center text-slate-400">
                      No tasks currently in your queue.
                    </td>
                  </tr>
                ) : (
                  tasks.slice(0, 5).map((task) => (
                    <tr key={task.id} className="hover:bg-slate-50/70 transition-colors">
                      <td className="px-6 py-4 font-mono text-xs text-slate-500">
                        {task.id.substring(0, 8)}...
                      </td>
                      <td className="px-6 py-4 font-mono font-medium text-blue-600">
                        {task.applicationReference || `${task.applicationId.substring(0, 8)}...`}{task.beneficiaryName&&<span className="block text-xs font-normal text-slate-600">{task.beneficiaryName} · {task.schemeName}</span>}
                      </td>
                      <td className="px-6 py-4 font-semibold text-slate-800">
                        {task.stage.replace(/_/g, ' ')}
                      </td>
                      <td className="px-6 py-4">
                        <StatusBadge status={task.status} type="task" />
                      </td>
                      <td className="px-6 py-4 text-xs font-medium text-amber-700">
                        {formatDate(task.dueAt)}
                      </td>
                      <td className="px-6 py-4 text-right">
                        <Link to="/officer/tasks">
                          <Button variant="outline" size="sm" className="h-8 text-xs">
                            Review Dossier <ArrowRight className="h-3 w-3 ml-1" />
                          </Button>
                        </Link>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </CardContent>
      </Card>
      {!isDemoDataMode&&<Card><CardHeader><CardTitle>Officer notifications</CardTitle><CardDescription>Assignment, report, follow-up and review events linked to your authenticated officer profile.</CardDescription></CardHeader><CardContent className="divide-y p-0">{inboxQuery.data?.content.length?inboxQuery.data.content.map(n=><div key={n.id} className="flex flex-wrap items-center justify-between gap-3 px-5 py-3"><div><Link to={`/officer/tasks/${n.taskId}`} className="text-sm font-semibold text-blue-700 hover:underline">{n.eventType.replace(/_/g,' ')}</Link><p className="mt-1 text-xs text-slate-600">{n.message}</p><p className="mt-1 text-[11px] text-slate-400">{new Date(n.createdAt).toLocaleString()}</p></div>{!n.read&&<button className="text-xs font-semibold text-slate-600 underline" onClick={async()=>{await officerWorkspaceApi.markRead(n.id);await queryClient.invalidateQueries({queryKey:['officer-notifications']})}}>Mark read</button>}</div>):<p className="p-5 text-sm text-slate-500">No notifications for this officer account.</p>}</CardContent></Card>}
    </div>
  )
}

