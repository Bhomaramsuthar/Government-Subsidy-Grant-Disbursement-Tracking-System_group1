import React, { useState } from 'react'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { applicationsApi } from '@/api/applications'
import { HistoricalOrders } from './HistoricalOrders'
import { verificationApi } from '@/api/verification'
import { officerWorkspaceApi } from '@/api/officerWorkspace'
import { useAuth } from '@/context/AuthContext'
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
  const [reasonByTask,setReasonByTask]=useState<Record<string,string>>({})
  const [profileForm,setProfileForm]=useState({officerId:'',displayName:'',officerType:'FIELD_VERIFICATION',stateCode:'',districtCode:'',blockCode:''})
  const [checklistForm,setChecklistForm]=useState({taskId:'',key:'',requirementName:'',description:'',instructions:'',mandatory:true})
  const {isDemoDataMode}=useAuth()
  const {data:profiles=[]}=useQuery({queryKey:['officer-profiles'],queryFn:officerWorkspaceApi.profiles,enabled:!isDemoDataMode})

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
    mutationFn: ({ taskId, officerId, reason }: { taskId: string; officerId: string; reason:string }) => verificationApi.reassignTask(taskId, officerId, reason),
    onSuccess: (_task, variables) => { client.invalidateQueries({ queryKey: ['admin-workflow-inspect', selectedAppId] }); client.invalidateQueries({ queryKey: ['officer-tasks'] }); toast.success(`Task assigned to ${variables.officerId}`, 'Work assigned') },
    onError: (err: Error) => toast.error(err.message || 'Could not assign this task', 'Assignment failed'),
  })
  const demoOfficers: [string,string][] = [
    ['OFFICER-FIELD', 'Field Verification Officer'], ['OFFICER-BLOCK', 'Block Programme Officer'],
    ['OFFICER-DISTRICT', 'District Nodal Officer'], ['OFFICER-STATE', 'State Review Officer'],
    ['OFFICER-FINANCE', 'Finance Sanction Officer · Maker'], ['OFFICER-FINANCE-02', 'Finance Sanction Officer · Checker'], ['OFFICER-001', 'General Verification Officer'],
  ]
  const officersForStage=(stage:string):[string,string][]=>{const type=stage==='INITIAL_REVIEW'?'FIELD_COORDINATOR':stage==='FIELD_VERIFICATION'?'FIELD_VERIFICATION':stage==='DISTRICT_REVIEW'?'DISTRICT_NODAL':stage==='SENIOR_APPROVAL'?'STATE_REVIEW':stage==='FINANCE_REVIEW'?'FINANCE_SANCTION':'';return isDemoDataMode?demoOfficers.filter(([id])=>type==='FIELD_COORDINATOR'?id.includes('FIELD'):type==='FIELD_VERIFICATION'?id.includes('FIELD'):type==='DISTRICT_NODAL'?id.includes('DISTRICT'):type==='STATE_REVIEW'?id.includes('STATE'):id.includes('FINANCE')):profiles.filter(p=>p.active&&p.officerType===type).map(p=>[p.officerId,`${p.displayName} · ${p.officerType.replace(/_/g,' ')}`] as [string,string])}
  const profileMutation=useMutation({mutationFn:()=>officerWorkspaceApi.createProfile(profileForm),onSuccess:()=>{setProfileForm({officerId:'',displayName:'',officerType:'FIELD_VERIFICATION',stateCode:'',districtCode:'',blockCode:''});client.invalidateQueries({queryKey:['officer-profiles']});toast.success('Officer profile created and eligible for stage assignments.','Profile registered')},onError:(e:Error)=>toast.error(e.message,'Profile registration failed')})
  const checklistMutation=useMutation({mutationFn:()=>officerWorkspaceApi.configureChecklist(checklistForm.taskId||workflow?.tasks?.find(t=>t.stage==='FIELD_VERIFICATION')?.id||workflow?.tasks?.[0]?.id||'',checklistForm.key,checklistForm),onSuccess:()=>{client.invalidateQueries({queryKey:['admin-workflow-inspect',selectedAppId]});toast.success('Requirement saved for this scheme and new verification tasks.','Checklist updated')},onError:(e:Error)=>toast.error(e.message,'Checklist update failed')})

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

      {!isDemoDataMode && <HistoricalOrders officers={officersForStage('SENIOR_APPROVAL')} inspect={setSelectedAppId}/>}
      {!isDemoDataMode&&<Card><CardHeader><CardTitle className="text-base">Officer profiles and jurisdiction</CardTitle><CardDescription>Profiles must match an existing login account role. District and state codes define the officer's assignment boundary.</CardDescription></CardHeader><CardContent><div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3"><Input label="Account officer ID" value={profileForm.officerId} onChange={e=>setProfileForm(p=>({...p,officerId:e.target.value}))} placeholder="Must match existing officer account"/><Input label="Officer name" value={profileForm.displayName} onChange={e=>setProfileForm(p=>({...p,displayName:e.target.value}))}/><label className="text-xs font-semibold text-slate-700">Officer function<select className="mt-1 block h-10 w-full rounded border border-slate-300 bg-white px-3 text-sm" value={profileForm.officerType} onChange={e=>setProfileForm(p=>({...p,officerType:e.target.value}))}>{['FIELD_COORDINATOR','FIELD_VERIFICATION','DISTRICT_NODAL','STATE_REVIEW','FINANCE_SANCTION'].map(x=><option key={x}>{x}</option>)}</select></label><Input label="State code" value={profileForm.stateCode} onChange={e=>setProfileForm(p=>({...p,stateCode:e.target.value}))}/><Input label="District code" value={profileForm.districtCode} onChange={e=>setProfileForm(p=>({...p,districtCode:e.target.value}))}/><Input label="Block code (optional)" value={profileForm.blockCode} onChange={e=>setProfileForm(p=>({...p,blockCode:e.target.value}))}/></div><Button className="mt-3" disabled={profileMutation.isPending||Object.values(profileForm).slice(0,5).some(v=>!v.trim())} onClick={()=>profileMutation.mutate()}>{profileMutation.isPending?'Saving profile…':'Register officer profile'}</Button><div className="mt-4 flex flex-wrap gap-2">{profiles.filter(p=>p.active).map(p=><span key={p.officerId} className="rounded-full bg-slate-100 px-3 py-1 text-xs">{p.displayName} · {p.officerType.replace(/_/g,' ')} · {p.districtCode}/{p.stateCode}</span>)}</div></CardContent></Card>}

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
                            <td className="px-4 py-3"><div className="flex min-w-72 flex-col gap-2"><div className="flex gap-2"><select className="min-w-0 flex-1 rounded border border-slate-300 bg-white px-2 py-1.5 text-xs" value={officerByTask[t.id] ?? t.assignedOfficerId ?? ''} onChange={e=>setOfficerByTask(old=>({...old,[t.id]:e.target.value}))}><option value="">Select registered officer</option>{officersForStage(t.stage).map(([id,label])=><option key={id} value={id}>{label}</option>)}</select><Button size="sm" variant="outline" disabled={assignmentMutation.isPending || t.status==='COMPLETED' || t.status==='CANCELLED' || !(officerByTask[t.id]??t.assignedOfficerId) || (reasonByTask[t.id]||'').trim().length<8} onClick={()=>assignmentMutation.mutate({taskId:t.id,officerId:officerByTask[t.id] ?? t.assignedOfficerId!,reason:reasonByTask[t.id]})}>{t.assignedOfficerId?'Reassign':'Assign work'}</Button></div><input className="rounded border border-slate-300 px-2 py-1 text-xs" placeholder="Required reason (at least 8 characters)" value={reasonByTask[t.id]||''} onChange={e=>setReasonByTask(old=>({...old,[t.id]:e.target.value}))}/></div></td>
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
                <div className="rounded-lg border border-blue-100 bg-blue-50/50 p-4"><h4 className="text-sm font-bold text-slate-900">Scheme field verification checklist</h4><p className="mt-1 text-xs text-slate-600">Checklist definitions are stored against this application's scheme and are copied into new field verification tasks.</p><div className="mt-3 grid gap-2 md:grid-cols-2"><select className="rounded border bg-white px-3 py-2 text-xs" value={checklistForm.taskId||workflow.tasks?.find(t=>t.stage==='FIELD_VERIFICATION')?.id||workflow.tasks?.[0]?.id||''} onChange={e=>setChecklistForm(p=>({...p,taskId:e.target.value}))}>{workflow.tasks?.map(t=><option key={t.id} value={t.id}>{t.stage.replace(/_/g,' ')} · {t.id.slice(0,8)}</option>)}</select><input className="rounded border bg-white px-3 py-2 text-xs" placeholder="Checklist item key, e.g. LAND_RECORD" value={checklistForm.key} onChange={e=>setChecklistForm(p=>({...p,key:e.target.value}))}/><input className="rounded border bg-white px-3 py-2 text-xs" placeholder="Requirement name" value={checklistForm.requirementName} onChange={e=>setChecklistForm(p=>({...p,requirementName:e.target.value}))}/><input className="rounded border bg-white px-3 py-2 text-xs" placeholder="Description" value={checklistForm.description} onChange={e=>setChecklistForm(p=>({...p,description:e.target.value}))}/><textarea className="rounded border bg-white px-3 py-2 text-xs md:col-span-2" placeholder="Officer verification instructions" value={checklistForm.instructions} onChange={e=>setChecklistForm(p=>({...p,instructions:e.target.value}))}/></div><label className="mt-2 flex items-center gap-2 text-xs"><input type="checkbox" checked={checklistForm.mandatory} onChange={e=>setChecklistForm(p=>({...p,mandatory:e.target.checked}))}/> Mandatory before report submission</label><Button size="sm" className="mt-3" disabled={checklistMutation.isPending||!checklistForm.key.trim()||!checklistForm.requirementName.trim()||!workflow.tasks?.length} onClick={()=>{const targetTaskId=checklistForm.taskId||workflow.tasks?.find(t=>t.stage==='FIELD_VERIFICATION')?.id||workflow.tasks?.[0]?.id;if(targetTaskId)checklistMutation.mutate()}}>{checklistMutation.isPending?'Saving checklist…':'Save scheme checklist requirement'}</Button></div>
              </div>
            )}
          </CardContent>
        </Card>}
      </div>
    </div>
  )
}

