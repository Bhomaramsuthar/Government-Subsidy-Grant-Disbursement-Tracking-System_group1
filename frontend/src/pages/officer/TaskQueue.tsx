import React, { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { verificationApi } from '@/api/verification'
import { useAuth } from '@/context/AuthContext'
import { Card, CardContent } from '@/components/ui/Card'
import { Button } from '@/components/ui/Button'
import { Input } from '@/components/ui/Input'
import { StatusBadge } from '@/components/common/StatusBadge'
import { PaginationControl } from '@/components/common/PaginationControl'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { EmptyState } from '@/components/ui/EmptyState'
import { Modal } from '@/components/ui/Modal'
import { useToast } from '@/components/ui/Toast'
import { formatDate } from '@/lib/utils'
import { ApplicationReviewModal } from './ApplicationReviewModal'
import type { TaskResponse } from '@/types/verification'
import {
  ListTodo,
  CheckCircle,
  AlertTriangle,
  UserCheck,
  ShieldCheck,
  Clock,
  ArrowRight,
  UserPlus,
} from 'lucide-react'

export const TaskQueue: React.FC = () => {
  const queryClient = useQueryClient()
  const { officerId, setOfficerId, isDemoDataMode, sessionUser } = useAuth()
  const canCoordinate=isDemoDataMode||sessionUser?.role==='FIELD_OFFICER'
  const navigate=useNavigate()
  const { success, error } = useToast()

  const [page, setPage] = useState(0)
  const [pageSize] = useState(10)
  const [filters,setFilters]=useState({applicationRef:'',beneficiaryName:'',schemeName:'',location:'',status:'',priority:'',fromDate:'',toDate:'',dueBefore:''})
  const [selectedTaskForReview, setSelectedTaskForReview] = useState<TaskResponse | null>(null)
  const [reassignModal, setReassignModal] = useState<{ isOpen: boolean; task: TaskResponse | null; newOfficerId: string; reason: string }>({
    isOpen: false,
    task: null,
    newOfficerId: '',
    reason: '',
  })

  // Fetch pending tasks for active officer
  const { data, isLoading, error: queueError } = useQuery({
    queryKey: ['officer-tasks', officerId, page, pageSize,filters],
    queryFn: () => verificationApi.getPendingTasks(officerId, page, pageSize, Object.fromEntries(Object.entries(filters).filter(([,value])=>value))), refetchInterval: 30000,
  })

  // Reassign mutation
  const reassignMutation = useMutation({
    mutationFn: ({ taskId, newId, reason }: { taskId: string; newId: string; reason: string }) =>
      verificationApi.reassignTask(taskId, newId, reason),
    onSuccess: (res) => {
      queryClient.invalidateQueries({ queryKey: ['officer-tasks'] })
      queryClient.invalidateQueries({ queryKey: ['officer-history'] })
      success(`Task successfully reassigned to ${res.assignedOfficerId}`, 'Task Reassigned')
      setReassignModal({ isOpen: false, task: null, newOfficerId: '', reason: '' })
    },
    onError: (err: Error) => error(err.message, 'Reassignment Failed'),
  })

  const tasks = data?.content || []
  const sanctionQueue = !isDemoDataMode && sessionUser?.role === "SANCTIONING_OFFICER"
  const financeQueue = !isDemoDataMode && sessionUser?.role === "FINANCE_OFFICER"
  const officerCategory = sanctionQueue ? "Sanctioning Officer" : financeQueue ? "Finance Officer" : sessionUser?.role === "FIELD_OFFICER" ? "Field Coordinator" : officerId.includes('FIELD') ? 'Field Verification Officer'
    : officerId.includes('BLOCK') ? 'Block Programme Officer'
    : officerId.includes('DISTRICT') ? 'District Nodal Officer'
    : officerId.includes('STATE') ? 'State Review Officer'
    : officerId.includes('FINANCE') ? 'Finance Sanction Officer' : 'General Verification Officer'

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">
            {sanctionQueue ? "Sanction queue" : financeQueue ? "Financial validation queue" : "Verification Task Queue"}
          </h1>
          <p className="text-sm text-slate-500 mt-1">
            Assigned verification workflows requiring statutory review and officer determination.
          </p>
        </div>
        <div className="flex items-center gap-2">
          <div className="text-right"><p className="text-xs font-semibold text-slate-800">{officerCategory}</p><span className="text-[11px] text-slate-500">Officer ID: <span className="font-mono">{officerId}</span></span></div>
        </div>
      </div>

      {/* Main Task Table Card */}
      <Card>
        <div className="p-4 border-b border-slate-200/80 flex items-center justify-between">
          <div className="flex items-center gap-2">
            <ListTodo className="h-4 w-4 text-blue-600" />
            <span className="text-xs font-semibold uppercase tracking-wider text-slate-700">
              Pending Docket Items ({data?.totalElements || tasks.length})
            </span>
          </div>
          <div className="text-xs text-slate-500">
            SLA Standard: <span className="font-semibold text-slate-800">72 Hours</span>
          </div>
        </div>

        <CardContent className="p-0">
          <div className="grid gap-3 border-b bg-slate-50/70 p-4 sm:grid-cols-2 xl:grid-cols-3">
            <Input aria-label="Application reference" placeholder="Application ID / reference" value={filters.applicationRef} onChange={e=>{setPage(0);setFilters(v=>({...v,applicationRef:e.target.value}))}} />
            <Input aria-label="Beneficiary name" placeholder="Beneficiary name" value={filters.beneficiaryName} onChange={e=>{setPage(0);setFilters(v=>({...v,beneficiaryName:e.target.value}))}} />
            <Input aria-label="Scheme" placeholder="Scheme name" value={filters.schemeName} onChange={e=>{setPage(0);setFilters(v=>({...v,schemeName:e.target.value}))}} />
            <Input aria-label="District or location" placeholder="District / location" value={filters.location} onChange={e=>{setPage(0);setFilters(v=>({...v,location:e.target.value}))}} />
            <select aria-label="Task status" className="h-10 rounded-md border border-slate-300 bg-white px-3 text-sm" value={filters.status} onChange={e=>{setPage(0);setFilters(v=>({...v,status:e.target.value}))}}><option value="">Open tasks</option><option value="PENDING">Pending</option><option value="ESCALATED">Escalated</option><option value="COMPLETED">Completed</option></select>
            <select aria-label="Priority" className="h-10 rounded-md border border-slate-300 bg-white px-3 text-sm" value={filters.priority} onChange={e=>{setPage(0);setFilters(v=>({...v,priority:e.target.value}))}}><option value="">Any priority</option><option value="OVERDUE">Overdue</option><option value="ESCALATED">Escalated</option><option value="NORMAL">On schedule</option></select>
            <label className="text-xs font-medium text-slate-600">Submitted from<Input aria-label="Submission date from" type="date" value={filters.fromDate.slice(0,10)} onChange={e=>{setPage(0);setFilters(v=>({...v,fromDate:e.target.value?`${e.target.value}T00:00:00`:''}))}} /></label>
            <label className="text-xs font-medium text-slate-600">Submitted to<Input aria-label="Submission date to" type="date" value={filters.toDate.slice(0,10)} onChange={e=>{setPage(0);setFilters(v=>({...v,toDate:e.target.value?`${e.target.value}T23:59:59`:''}))}} /></label>
            <label className="text-xs font-medium text-slate-600">Deadline before<Input aria-label="Deadline before" type="date" value={filters.dueBefore.slice(0,10)} onChange={e=>{setPage(0);setFilters(v=>({...v,dueBefore:e.target.value?`${e.target.value}T23:59:59`:''}))}} /></label>
          </div>
          {isLoading ? (
            <LoadingSpinner text="Loading assigned tasks..." />
          ) : queueError ? (<p role="alert" className="p-6 text-rose-700">{queueError.message}</p>) : tasks.length === 0 ? (
            <div className="p-8">
              <EmptyState
                icon={<CheckCircle className="h-8 w-8 text-emerald-500" />}
                title="All caught up!"
                description={`No pending verification tasks currently assigned to officer "${officerId}". Check other officer queues using the top role bar.`}
              />
            </div>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm text-slate-600">
                <thead className="bg-slate-50 border-b border-slate-200 text-xs font-semibold text-slate-700 uppercase tracking-wider">
                  <tr>
                    <th className="px-6 py-3.5">Task ID</th>
                    <th className="px-6 py-3.5">Application ID</th>
                    <th className="px-6 py-3.5">Verification Stage</th>
                    <th className="px-6 py-3.5">Status</th>
                    <th className="px-6 py-3.5">Due SLA Date</th>
                    <th className="px-6 py-3.5 text-right">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {tasks.map((task) => (
                    <tr key={task.id} className="hover:bg-slate-50/70 transition-colors">
                      <td className="px-6 py-4 font-mono text-xs text-slate-500">
                        {task.id.substring(0, 8)}...
                      </td>
                      <td className="px-6 py-4 font-medium text-blue-700">
                        <span>{task.applicationReference || `${task.applicationId.substring(0, 8)}...`}</span>{task.beneficiaryName&&<span className="block text-xs font-normal text-slate-600">{task.beneficiaryName} · {task.schemeName}</span>}
                        {(sanctionQueue || financeQueue) && <small className="block text-slate-600">{task.district} · Requested ₹{task.requestedAmount?.toLocaleString('en-IN')} · Score {task.eligibilityScore ?? '—'} · {task.priority}{task.submittedAt && ' · Submitted '+formatDate(task.submittedAt)}</small>}
                      </td>
                      <td className="px-6 py-4 font-semibold text-slate-800">
                        {task.stage.replace(/_/g, ' ')}
                      </td>
                      <td className="px-6 py-4">
                        <StatusBadge status={task.status} type="task" />
                      </td>
                      <td className="px-6 py-4 text-xs font-medium text-amber-700 flex items-center gap-1.5 pt-5">
                        <Clock className="h-3.5 w-3.5" />
                        <span>{formatDate(task.dueAt)}</span>
                      </td>
                      <td className="px-6 py-4 text-right">
                        <div className="flex items-center justify-end gap-2">
                          {isDemoDataMode||!(sessionUser?.role==='FIELD_OFFICER'&&task.stage==='FIELD_VERIFICATION')?<Button
                            variant="primary" size="sm"
                            onClick={() => isDemoDataMode ? setSelectedTaskForReview(task) : navigate(`/officer/tasks/${task.id}`)}
                            className="h-8 text-xs"
                          >
                            {isDemoDataMode?'Review & Decide':'Open workspace'} <ArrowRight className="h-3.5 w-3.5 ml-1" />
                          </Button>:<Button variant="primary" size="sm" onClick={()=>navigate(`/officer/tasks/${task.id}`)} className="h-8 text-xs">Coordinate assignment</Button>}

                          {canCoordinate&&(isDemoDataMode||task.stage==='FIELD_VERIFICATION')&&<Button
                            variant="outline"
                            size="sm"
                            onClick={() =>
                              setReassignModal({
                                isOpen: true,
                                task,
                                newOfficerId: 'OFFICER-002',
                                reason: '',
                              })
                            }
                            title="Reassign Task"
                            className="h-8 px-2 text-xs"
                          >
                            <UserPlus className="h-3.5 w-3.5 mr-1" /> Reassign
                          </Button>}
                        </div>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}

          {data && (
            <PaginationControl
              currentPage={page}
              totalPages={data.totalPages}
              totalElements={data.totalElements}
              pageSize={pageSize}
              onPageChange={(p) => setPage(p)}
            />
          )}
        </CardContent>
      </Card>

      {/* Review Modal */}
      <ApplicationReviewModal
        isOpen={Boolean(selectedTaskForReview)}
        onClose={() => setSelectedTaskForReview(null)}
        task={selectedTaskForReview}
        officerId={officerId}
      />

      {/* Reassign Modal */}
      <Modal
        isOpen={reassignModal.isOpen}
        onClose={() => setReassignModal({ isOpen: false, task: null, newOfficerId: '', reason: '' })}
        title="Reassign Verification Task"
        description="Transfer this verification task to another qualified review officer."
        maxWidth="sm"
      >
        <div className="space-y-4">
          <Input
            label="Target Officer ID"
            placeholder="e.g. OFFICER-002 or OFFICER-FINANCE"
            value={reassignModal.newOfficerId}
            onChange={(e) =>
              setReassignModal((prev) => ({ ...prev, newOfficerId: e.target.value }))
            }
            required
          />
          <Input label="Reason for reassignment" placeholder="Explain why this task is being transferred" value={reassignModal.reason} onChange={(e) => setReassignModal((prev) => ({ ...prev, reason: e.target.value }))} required />

          <div className="flex items-center justify-end gap-2 pt-2 border-t border-slate-100">
            <Button
              variant="outline"
              size="sm"
              onClick={() => setReassignModal({ isOpen: false, task: null, newOfficerId: '', reason: '' })}
              disabled={reassignMutation.isPending}
            >
              Cancel
            </Button>
            <Button
              variant="primary"
              size="sm"
              onClick={() => {
                if (reassignModal.task && reassignModal.newOfficerId && reassignModal.reason.trim().length >= 8) {
                  reassignMutation.mutate({
                    taskId: reassignModal.task.id,
                    newId: reassignModal.newOfficerId,
                    reason: reassignModal.reason,
                  })
                }
              }}
              isLoading={reassignMutation.isPending}
            >
              Confirm Transfer
            </Button>
          </div>
        </div>
      </Modal>
    </div>
  )
}

