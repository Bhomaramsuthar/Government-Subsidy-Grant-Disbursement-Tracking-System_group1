import React, { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { applicationsApi } from '@/api/applications'
import { verificationApi } from '@/api/verification'
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from '@/components/ui/Card'
import { Button } from '@/components/ui/Button'
import { Input } from '@/components/ui/Input'
import { StatusBadge } from '@/components/common/StatusBadge'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { formatDate, formatCurrency } from '@/lib/utils'
import { useToast } from '@/components/ui/Toast'
import {
  ShieldCheck,
} from 'lucide-react'

export const VerificationManagement: React.FC = () => {
  const client = useQueryClient()
  const toast = useToast()
  const [selectedAppId, setSelectedAppId] = useState('')
  const [inputAppId, setInputAppId] = useState('')
  const [officerByTask, setOfficerByTask] = useState<Record<string, string>>({})

  // Recent applications under verification
  const { data: appsData, isLoading: appsLoading } = useQuery({
    queryKey: ['verification-apps'],
    queryFn: () => applicationsApi.listApplications({ status: 'UNDER_VERIFICATION', page: 0, size: 20 }), refetchInterval: 30000,
  })

  // Full workflow for selected application
  const { data: workflow, isLoading: workflowLoading, isError: workflowError } = useQuery({
    queryKey: ['admin-workflow-inspect', selectedAppId],
    queryFn: () => verificationApi.getWorkflow(selectedAppId),
    enabled: Boolean(selectedAppId),
    retry: false,
  })

  const applications = appsData?.content || []
  const assignmentMutation = useMutation({
    mutationFn: ({ taskId, officerId }: { taskId: string; officerId: string }) => verificationApi.reassignTask(taskId, officerId),
    onSuccess: (_task, variables) => { client.invalidateQueries({ queryKey: ['admin-workflow-inspect', selectedAppId] }); client.invalidateQueries({ queryKey: ['officer-tasks'] }); toast.success(`Task assigned to ${variables.officerId}`, 'Work assigned') },
    onError: (err: Error) => toast.error(err.message || 'Could not assign this task', 'Assignment failed'),
  })
  const officers = [
    ['OFFICER-FIELD', 'Field Verification Officer'], ['OFFICER-BLOCK', 'Block Programme Officer'],
    ['OFFICER-DISTRICT', 'District Nodal Officer'], ['OFFICER-STATE', 'State Review Officer'],
    ['OFFICER-FINANCE', 'Finance Sanction Officer · Maker'], ['OFFICER-FINANCE-02', 'Finance Sanction Officer · Checker'], ['OFFICER-001', 'General Verification Officer'],
  ]
  const suggestedOfficer = (stage: string) => stage.includes('FIELD') ? officers[0][0] : stage.includes('DISTRICT') ? officers[2][0] : stage.includes('FINANCE') ? officers[4][0] : stage.includes('SENIOR') ? officers[3][0] : officers[1][0]

  return (
    <div className="space-y-6">
      {/* Header */}
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">
          Verification Workflow Control & Governance
        </h1>
        <p className="text-sm text-slate-500 mt-1">
          Supervise multi-tier review pipelines, inspect verification SLAs, and audit separation-of-duties compliance.
        </p>
      </div>

      <div className="grid grid-cols-1 gap-6">
        <Card className="w-full">
          <CardHeader className="pb-3">
            <CardTitle className="text-sm">Active Applications</CardTitle>
            <CardDescription className="text-xs">
              Claims currently in the verification stage
            </CardDescription>
          </CardHeader>
          <CardContent className="space-y-3">
            <div className="flex gap-2">
              <Input
                placeholder="Application UUID..."
                value={inputAppId}
                onChange={(e) => setInputAppId(e.target.value)}
                className="h-8 text-xs"
              />
              <Button
                variant="outline"
                size="sm"
                onClick={() => setSelectedAppId(inputAppId.trim())}
                className="h-8 px-2.5 text-xs"
              >
                Inspect
              </Button>
            </div>

            <div className="grid max-h-52 grid-cols-1 gap-2 overflow-y-auto sm:grid-cols-2 xl:grid-cols-3">
              {appsLoading ? (
                <LoadingSpinner size="sm" />
              ) : applications.length === 0 ? (
                <div className="p-4 text-center text-xs text-slate-400">
              <div className="mx-auto max-w-md p-4 text-center"><p className="text-sm font-semibold text-slate-700">No open verification work is waiting for assignment.</p><p className="mt-2 text-xs leading-relaxed text-slate-500">When a beneficiary submits an eligible application, the workflow creates stage tasks automatically. Inspect the application here to assign each open task to a Field, Block, District, State, or Finance officer. Assigned work appears in that officer’s own dashboard.</p><Link to="/admin/applications"><Button size="sm" variant="outline" className="mt-3">Open application register</Button></Link></div>
                </div>
              ) : (
                applications.map((app) => {
                  const isSelected = selectedAppId === app.id
                  return (
                    <button
                      key={app.id}
                      onClick={() => {
                        setSelectedAppId(app.id)
                        setInputAppId(app.id)
                      }}
                      className={`w-full text-left p-3 rounded-lg transition-all ${
                        isSelected
                          ? 'bg-blue-50 border border-blue-200'
                          : 'hover:bg-slate-50'
                      }`}
                    >
                      <div className="flex items-center justify-between">
                        <span className="font-mono font-semibold text-xs text-blue-600">
                          {app.referenceNumber}
                        </span>
                        <StatusBadge status={app.status} />
                      </div>
                      <div className="text-[11px] text-slate-500 mt-1 flex justify-between">
                        <span>{app.currentVerificationStage?.replace(/_/g, ' ') || 'Stage 1'}</span>
                        <span>{formatCurrency(app.requestedAmount)}</span>
                      </div>
                    </button>
                  )
                })
              )}
            </div>
          </CardContent>
        </Card>

        {selectedAppId && <Card className="w-full">
          <CardHeader className="pb-3 border-b border-slate-100"><CardTitle className="text-base">Verification record · {applications.find(a=>a.id===selectedAppId)?.referenceNumber || selectedAppId}</CardTitle><CardDescription className="text-xs">Task decisions, assigned officers, and complete remarks.</CardDescription></CardHeader>
          <CardContent className="pt-4">
            {workflowLoading ? (
              <LoadingSpinner text="Retrieving workflow state..." />
            ) : workflowError || !workflow ? (
              <div className="p-8 text-center space-y-3">
                <p className="text-sm font-semibold text-slate-800">
                  {workflowError ? 'Could not retrieve the verification record' : 'No verification record is available yet'}
                </p>
                <p className="text-xs text-slate-500">{workflowError ? 'Check the application identifier and backend connection, then try Inspect again.' : 'A record appears after the application enters verification.'}</p>
              </div>
            ) : (
              <div className="space-y-6">
                {/* Individual Tasks Table */}
                <div>
                  <h4 className="text-xs font-bold uppercase tracking-wider text-slate-700 mb-2">
                    Executed Verification Tasks ({workflow.tasks?.length || 0})
                  </h4>
                  <div className="border border-slate-200 rounded-lg overflow-hidden text-xs">
                    <table className="w-full text-left text-slate-600">
                      <thead className="bg-slate-50 border-b border-slate-200 text-slate-700 uppercase font-semibold">
                        <tr>
                          <th className="px-4 py-2.5">Stage</th>
                          <th className="px-4 py-2.5">Assigned Officer</th>
                          <th className="px-4 py-2.5">Work routing</th>
                          <th className="px-4 py-2.5">Status</th>
                          <th className="px-4 py-2.5">Decision</th>
                          <th className="px-4 py-2.5">Remarks</th>
                          <th className="px-4 py-2.5">Completed At</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-100">
                        {workflow.tasks?.map((t) => (
                          <tr key={t.id} className="hover:bg-slate-50/50">
                            <td className="px-4 py-3 font-semibold text-slate-900">
                              {t.stage.replace(/_/g, ' ')}
                            </td>
                            <td className="px-4 py-3 font-mono text-slate-600">
                              <span>{t.assignedOfficerType?.replace(/_/g, ' ') || (t.assignedOfficerId ? 'Officer' : 'Unassigned')}</span><br/><span className="text-[10px] text-slate-400">{t.assignedOfficerId || 'No officer selected'}</span>
                            </td>
                            <td className="px-4 py-3"><div className="flex min-w-64 gap-2"><select className="min-w-0 flex-1 rounded border border-slate-300 bg-white px-2 py-1.5 text-xs" value={officerByTask[t.id] ?? t.assignedOfficerId ?? suggestedOfficer(t.stage)} onChange={e=>setOfficerByTask(old=>({...old,[t.id]:e.target.value}))}>{officers.map(([id,label])=><option key={id} value={id}>{label}</option>)}</select><Button size="sm" variant="outline" disabled={assignmentMutation.isPending || t.status==='COMPLETED' || t.status==='CANCELLED'} onClick={()=>assignmentMutation.mutate({taskId:t.id,officerId:officerByTask[t.id] ?? t.assignedOfficerId ?? suggestedOfficer(t.stage)})}>{t.assignedOfficerId?'Reassign':'Assign work'}</Button></div></td>
                            <td className="px-4 py-3">
                              <StatusBadge status={t.status} type="task" />
                            </td>
                            <td className="px-4 py-3">
                              {t.decision ? (
                                <StatusBadge status={t.decision} type="decision" />
                              ) : (
                                '—'
                              )}
                            </td>
                            <td className="px-4 py-3 text-slate-600 min-w-64 max-w-md">
                              <div title={t.comments || undefined} className="max-h-24 overflow-y-auto whitespace-pre-wrap break-words rounded bg-slate-50 p-2">{t.comments || '—'}</div>
                            </td>
                            <td className="px-4 py-3 text-slate-400">
                              {formatDate(t.completedAt)}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </div>
              </div>
            )}
          </CardContent>
        </Card>}
      </div>
    </div>
  )
}

