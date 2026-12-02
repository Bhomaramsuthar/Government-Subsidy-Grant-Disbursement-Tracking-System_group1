import React from 'react'
import { useLocation, useParams, Link } from 'react-router-dom'
import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '@/api/client'
import type { ApiResponse } from '@/types/api'
import { applicationsApi } from '@/api/applications'
import { schemesApi } from '@/api/schemes'
import { eligibilityApi } from '@/api/eligibility'
import { verificationApi } from '@/api/verification'
import { complianceApi } from '@/api/compliance'
import { BeneficiaryUtilization } from '@/pages/officer/UtilizationWorkspace'
import { applicationDocumentsApi } from '@/api/applicationDocuments'
import { DocumentVersions } from './DocumentVersions'
import { ApplicationTimeline } from './ApplicationTimeline'
import { ApplicationClarifications } from './ApplicationClarifications'
import { ApplicationFinance } from './ApplicationFinance'
import { notificationsApi } from '@/api/notifications'
import { useAuth } from '@/context/AuthContext'
import { Card, CardContent, CardHeader, CardTitle, CardDescription } from '@/components/ui/Card'
import { Button } from '@/components/ui/Button'
import { StatusBadge } from '@/components/common/StatusBadge'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'
import { useToast } from '@/components/ui/Toast'
import { formatCurrency, formatDateTime, formatDate } from '@/lib/utils'
import type { CriterionResult } from '@/types/eligibility'
import { parseCriterionResults } from '@/lib/parseCriterionResults'
import {
  ArrowLeft,
  CheckCircle2,
  XCircle,
  Clock,
  ShieldCheck,
  FileText,
  AlertTriangle,
  RotateCcw,
  Check,
  ListOrdered,
} from 'lucide-react'

export const ApplicationTracker: React.FC = () => {
  const { role, isDemoDataMode } = useAuth()
  const { id } = useParams<{ id: string }>()
  const { hash } = useLocation()
  const queryClient = useQueryClient()
  const { success, error } = useToast()
  const [documentProgress, setDocumentProgress] = React.useState<number>()

  // 1. Fetch Application
  const { data: app, isLoading: appLoading, error: appError } = useQuery({
    queryKey: ['application-track', id],
    queryFn: () => applicationsApi.getApplication(id!),
    enabled: Boolean(id),
  })

  React.useEffect(() => {
    if (app && /^#[a-z-]+$/.test(hash)) document.getElementById(hash.slice(1))?.scrollIntoView()
  }, [app, hash])
  const complianceHistory = useQuery({
    queryKey: ['compliance-history', id],
    enabled: Boolean(id && app && !isDemoDataMode && role === 'BENEFICIARY'),
    queryFn: async () => (await apiClient.get<ApiResponse<ComplianceHistoryEntry[]>>('/api/v1/applications/' + id + '/compliance-history')).data.data,
  })

  // 2. Fetch Scheme
  const { data: scheme } = useQuery({
    queryKey: ['scheme-track', app?.schemeId],
    queryFn: () => schemesApi.getScheme(app!.schemeId),
    enabled: Boolean(app?.schemeId),
  })

  // 3. Fetch Eligibility Assessment
  const { data: assessment, isLoading: assessmentLoading } = useQuery({
    queryKey: ['eligibility-track', id],
    queryFn: () => eligibilityApi.getAssessment(id!),
    enabled: Boolean(id && app && app.status !== 'DRAFT' && (isDemoDataMode || role !== 'BENEFICIARY')),
    retry: 1,
  })

  // 4. Fetch Verification Workflow
  const { data: workflow, isLoading: workflowLoading } = useQuery({
    queryKey: ['workflow-track', id],
    queryFn: () => verificationApi.getWorkflow(id!),
    enabled: Boolean(id && app && (isDemoDataMode || role !== 'BENEFICIARY') && (app.status === 'UNDER_VERIFICATION' || app.status === 'APPROVED' || app.status === 'REJECTED' || app.status === 'RETURNED_FOR_CORRECTION')),
    retry: 1,
  })

  const flags = useQuery({
    queryKey: ['application-non-compliance', id],
    queryFn: () => complianceApi.applicationFlags(id!),
    enabled: Boolean(id && app && role === 'BENEFICIARY' && !isDemoDataMode),
  })
  const { data: complianceItems = [], isLoading: complianceLoading, error: complianceError } = useQuery({
    queryKey: ['application-compliance', id],
    queryFn: () => complianceApi.listByApplication(id!),
    enabled: Boolean(id && app),
  })
  const { data: reminderInbox = [], isLoading: remindersLoading } = useQuery({
    queryKey: ['beneficiary-reminders', id],
    queryFn: () => notificationsApi.list(id!),
    enabled: Boolean(id && app && role === 'BENEFICIARY'),
    refetchInterval: 60000,
  })
  const complianceMutation = useMutation({
    mutationFn: async ({ requirementId, notes, file, category }: { requirementId: string; notes: string; file?:File; category?:string }) => {
      const uploaded=file?await applicationDocumentsApi.upload(id!,app!.beneficiaryId,file,category||'Compliance evidence',notes):undefined
      return complianceApi.submit(requirementId,notes,uploaded?.id)
    },
    onSuccess: () => { queryClient.invalidateQueries({ queryKey: ['application-compliance', id] }); queryClient.invalidateQueries({ queryKey: ['compliance-history', id] }); queryClient.invalidateQueries({ queryKey: ['beneficiary-metrics'] }); success('Supporting information submitted for review', 'Submission received') },
    onError: (err: Error) => error(err.message, 'Submission failed'),
  })
  const { data: applicationDocuments = [], isLoading: documentsLoading, error: documentsError } = useQuery({
    queryKey: ['application-documents', id],
    queryFn: () => applicationDocumentsApi.list(id!),
    enabled: Boolean(id && app && role === 'BENEFICIARY'),
  })
  const documentMutation = useMutation({
    mutationFn: ({ file, documentType, notes }: { file: File; documentType: string; notes: string }) =>
      applicationDocumentsApi.upload(id!, app!.beneficiaryId, file, documentType, notes, setDocumentProgress),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['application-documents', id] })
      queryClient.invalidateQueries({ queryKey: ['clarification-evidence', id] })
      success('Document stored and made available to assigned verification officers', 'Document uploaded')
    },
    onError: (err: Error) => error(err.message, 'Document upload failed'),
  })



  if (appLoading) {
    return <LoadingSpinner text="Retrieving application lifecycle telemetry..." />
  }

  if (!app) {
    return (
      <div className="p-8 text-center space-y-4">
        <h2 className="text-xl font-bold text-slate-800">Application unavailable</h2>
        {appError && <p role="alert">{appError.message}</p>}
        <Link to="/beneficiary/applications">
          <Button variant="outline">Back to My Applications</Button>
        </Link>
      </div>
    )
  }

  // Parse assessment details JSON
  const criterionResults: CriterionResult[] = parseCriterionResults(assessment?.assessmentDetails)

  // Parse statusHistory: "STATUS:ISO-TIMESTAMP"
  const historyItems = (app.statusHistory || []).map((entry, index) => {
    const colonIdx = entry.indexOf(':')
    if (colonIdx === -1) return { status: entry, time: app.createdAt }
    const st = entry.substring(0, colonIdx)
    const tm = entry.substring(colonIdx + 1)
    return { status: st, time: tm }
  })

  return (
    <div className="max-w-4xl mx-auto space-y-6">
      {/* Top Navigation */}
      <div className="flex items-center justify-between">
        <Link
          to="/beneficiary/applications"
          className="inline-flex items-center text-xs font-semibold text-slate-500 hover:text-slate-800 transition-colors"
        >
          <ArrowLeft className="h-3.5 w-3.5 mr-1" /> Back to Applications List
        </Link>
      </div>

      {/* Primary Header Card */}
      <Card>
        <CardContent className="p-6">
          <div className="flex flex-col md:flex-row md:items-center justify-between gap-4">
            <div>
              <div className="flex items-center gap-2.5">
                <h1 className="text-xl font-bold font-mono text-slate-900 tracking-tight">
                  {app.referenceNumber}
                </h1>
                <StatusBadge status={app.status} />
              </div>
              <p className="text-sm font-semibold text-slate-700 mt-1">
                Scheme: {scheme?.name || app.schemeId}
              </p>
              <div className="flex items-center gap-4 text-xs text-slate-500 mt-2">
                <span>{app.submittedAt ? 'Submitted ' + formatDate(app.submittedAt) : 'Draft created ' + formatDate(app.createdAt)}</span>
                <span>Updated {formatDateTime(app.updatedAt)}</span>
                <span>•</span>
                <span>{app.currentVerificationStage?.replaceAll('_', ' ')}</span>
              </div>
            </div>

            <div className="text-left md:text-right p-4 bg-slate-50 rounded-xl border border-slate-100">
              <span className="text-xs font-semibold uppercase text-slate-500">
                Requested Grant Amount
              </span>
              <div className="text-2xl font-black text-slate-900 mt-0.5">
                {formatCurrency(app.requestedAmount)}
              </div>
            </div>
          </div>

          {/* If DRAFT, offer submit button */}
          {app.status === 'DRAFT' && (
            <div className="mt-4 p-4 bg-amber-50 border border-amber-200 rounded-lg flex items-center justify-between">
              <div className="text-xs text-amber-900">Review this draft before submitting it for eligibility assessment.</div>
              <Link className="text-sm font-semibold text-blue-700 underline" to={'/beneficiary/apply/' + app.schemeId + '?draft=' + app.id}>Resume draft</Link>
            </div>
          )}
        </CardContent>
      </Card>

      {role === 'BENEFICIARY' && !isDemoDataMode && <>
        <ApplicationTimeline applicationId={app.id} />
        <ApplicationClarifications applicationId={app.id} beneficiary />
        <ApplicationFinance applicationId={app.id} />
      </>}
      {role === 'BENEFICIARY' && <Card>
        <CardHeader><CardTitle className="text-sm">Compliance reminder inbox</CardTitle><CardDescription className="text-xs">Persistent notifications for this application. Delivery status reflects the recorded channel.</CardDescription></CardHeader>
        <CardContent>{remindersLoading?<LoadingSpinner size="sm"/>:reminderInbox.length?<div className="divide-y">{reminderInbox.map(n=><div key={n.id} className="py-3"><div className="flex flex-wrap justify-between gap-2"><p className="text-sm font-semibold">{n.templateCode.replace('COMPLIANCE_','').replaceAll('_',' ')}</p><span className="rounded-full bg-slate-100 px-2 py-1 text-[10px] font-bold">{n.status}</span></div><p className="mt-1 text-sm text-slate-700">{n.messageBody}</p><p className="mt-1 text-xs text-slate-500">Created {formatDateTime(n.createdAt)}{n.failureReason?` · ${n.failureReason}`:''}</p></div>)}</div>:<p className="py-4 text-sm text-slate-500">No compliance reminders for this application yet.</p>}</CardContent>
      </Card>}

      {role === 'BENEFICIARY' && id && !isDemoDataMode && <BeneficiaryUtilization applicationId={id} beneficiaryId={app.beneficiaryId} />}
      {flags.error && <p role="alert">{flags.error.message}</p>}
      {flags.data?.filter(flag => flag.status !== 'RESOLVED').map(flag =>
        <p key={flag.id} role="alert" className="rounded border border-amber-200 bg-amber-50 p-3">
          {flag.severity} non-compliance · {flag.daysOverdue ?? '—'} days overdue · {flag.status}
        </p>)}
      {role === 'BENEFICIARY' && !isDemoDataMode && <Card id="application-compliance">
        <CardHeader><CardTitle className="text-sm">Required information and documents</CardTitle><CardDescription className="text-xs">Submit evidence against each requirement. The review decision is recorded by an assigned officer.</CardDescription></CardHeader>
        <CardContent className="space-y-3">{complianceHistory.error && <p role="alert">{complianceHistory.error.message}</p>}{complianceError ? <p role="alert">{complianceError.message}</p> : complianceLoading ? <LoadingSpinner size="sm"/> : !complianceItems.length ? <p>No compliance requirements for this application.</p> : complianceItems.map(item=><DocumentRequirement key={item.id} item={item} history={complianceHistory.data?.filter(entry => entry.requirementId === item.id) || []} busy={complianceMutation.isPending} onSubmit={(notes,file,category)=>complianceMutation.mutate({requirementId:item.id,notes,file,category})}/>)}</CardContent>
      </Card>}

      {role === 'BENEFICIARY' && !isDemoDataMode && <Card id="supporting-documents">
        <CardHeader><CardTitle className="text-sm">Application documents</CardTitle><CardDescription className="text-xs">Upload PDF, JPG, PNG, DOC, DOCX or TXT. Each upload is signature checked, checksummed and versioned (10 MB maximum).</CardDescription></CardHeader>
        <CardContent className="space-y-4">
          <form className="grid gap-3 rounded-lg border border-slate-200 bg-slate-50 p-4 sm:grid-cols-2" onSubmit={event => {
            event.preventDefault()
            const form = new FormData(event.currentTarget)
            const file = form.get('file')
            if (file instanceof File && file.size) {
              setDocumentProgress(0)
              documentMutation.mutate({ file, documentType: String(form.get('documentType')), notes: String(form.get('notes') || '') })
            }
          }}>
            <label className="text-xs font-semibold text-slate-700">Document category<select name="documentType" className="mt-1 block h-10 w-full rounded-md border border-slate-300 bg-white px-3 text-sm"><option>Identity proof</option><option>Land record</option><option>Income certificate</option><option>Bank account proof</option><option>Invoice or quotation</option><option>Utilization evidence</option><option>Other supporting document</option></select></label>
            <label className="text-xs font-semibold text-slate-700">Choose file<input name="file" type="file" accept=".jpg,.jpeg,.png,.pdf,.doc,.docx,.txt" required className="mt-1 block w-full rounded-md border border-slate-300 bg-white p-2 text-xs" /></label>
            <label className="text-xs font-semibold text-slate-700 sm:col-span-2">Notes<textarea name="notes" rows={2} maxLength={1000} placeholder="Optional context for the reviewing officer" className="mt-1 block w-full rounded-md border border-slate-300 bg-white p-2 text-sm" /></label>
            <div className="sm:col-span-2 flex justify-end"><Button type="submit" isLoading={documentMutation.isPending} disabled={documentMutation.isPending}>Upload document</Button></div>
          </form>
          {documentMutation.isPending && <progress aria-label="Document upload progress" max={100} value={documentProgress} />}
          {documentsError ? <p role="alert">{documentsError.message}</p> : documentsLoading ? <LoadingSpinner size="sm" />
            : applicationDocuments.length ? <div className="divide-y divide-slate-100">
              {applicationDocuments.map(document => <DocumentVersions key={document.id} document={document} />)}
            </div> : <p className="text-sm text-slate-600">No files uploaded for this application yet.</p>}
        </CardContent>
      </Card>}

      {/* Grid: Status History Stepper & Verification Stages */}
      {(isDemoDataMode || role !== 'BENEFICIARY') && <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
        {/* Status Transition History (Left 1 Col) */}
        <Card className="md:col-span-1">
          <CardHeader className="pb-3">
            <CardTitle className="text-sm flex items-center gap-2">
              <Clock className="h-4 w-4 text-blue-600" />
              Audit Status Log
            </CardTitle>
            <CardDescription className="text-xs">Immutable lifecycle transitions</CardDescription>
          </CardHeader>
          <CardContent className="pt-0">
            {historyItems.length === 0 ? (
              <p className="text-xs text-slate-400 italic">No transitions logged yet.</p>
            ) : (
              <div className="relative pl-6 space-y-5 before:absolute before:left-2 before:top-2 before:bottom-2 before:w-0.5 before:bg-slate-200">
                {historyItems.map((item, idx) => (
                  <div key={idx} className="relative">
                    <div className="absolute -left-6 top-1 h-3.5 w-3.5 rounded-full bg-blue-600 border-2 border-white ring-1 ring-blue-300" />
                    <div>
                      <p className="text-xs font-semibold text-slate-800 uppercase tracking-wider">
                        {item.status.replace(/_/g, ' ')}
                      </p>
                      <p className="text-[11px] text-slate-400 mt-0.5">
                        {formatDateTime(item.time)}
                      </p>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </CardContent>
        </Card>

        {/* Verification Workflow Stages (Right 2 Cols) */}
        <Card className="md:col-span-2">
          <CardHeader className="pb-3">
            <CardTitle className="text-sm flex items-center gap-2">
              <ShieldCheck className="h-4 w-4 text-indigo-600" />
              Multi-Stage Verification Pipeline
            </CardTitle>
            <CardDescription className="text-xs">
              Sequential review gates conditioned on score and sanction limits
            </CardDescription>
          </CardHeader>
          <CardContent className="pt-0 space-y-4">
            {!workflow ? (
              <div className="p-6 text-center text-xs text-slate-400 border border-dashed border-slate-200 rounded-lg">
                {app.status === 'DRAFT' || app.status === 'SUBMITTED' || app.status === 'ELIGIBILITY_REVIEW'
                  ? 'Verification workflow will initiate once eligibility assessment completes.'
                  : 'No active verification workflow found for this application.'}
              </div>
            ) : (
              <>
                {/* Horizontal stage badges */}
                <div className="flex flex-wrap gap-2 p-3 bg-slate-50 border border-slate-200 rounded-xl">
                  {workflow.stages?.map((stageName, sIdx) => {
                    const isDone = sIdx < workflow.currentStageIndex || workflow.status === 'COMPLETED'
                    const isCurrent = sIdx === workflow.currentStageIndex && workflow.status !== 'COMPLETED'

                    return (
                      <div
                        key={stageName}
                        className={`flex items-center gap-1.5 px-3 py-1 rounded-md text-xs font-medium border ${
                          isDone
                            ? 'bg-emerald-50 border-emerald-300 text-emerald-800 font-semibold'
                            : isCurrent
                            ? 'bg-blue-600 border-blue-600 text-white font-bold shadow-xs'
                            : 'bg-white border-slate-200 text-slate-500'
                        }`}
                      >
                        {isDone ? (
                          <Check className="h-3 w-3" />
                        ) : (
                          <span className="h-4 w-4 rounded-full bg-slate-200 text-slate-700 text-[10px] flex items-center justify-center font-bold">
                            {sIdx + 1}
                          </span>
                        )}
                        <span>{stageName.replace(/_/g, ' ')}</span>
                      </div>
                    )
                  })}
                </div>

                {/* Tasks List */}
                <div className="space-y-2 mt-3">
                  <h4 className="text-xs font-bold uppercase tracking-wider text-slate-700">
                    Verification Task History ({workflow.tasks?.length || 0})
                  </h4>
                  {workflow.tasks?.map((task) => (
                    <div
                      key={task.id}
                      className="p-3 bg-white border border-slate-200 rounded-lg text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-2 shadow-xs"
                    >
                      <div>
                        <div className="flex items-center gap-2">
                          <span className="font-semibold text-slate-900">
                            {task.stage.replace(/_/g, ' ')}
                          </span>
                          <StatusBadge status={task.status} type="task" />
                          {task.decision && <StatusBadge status={task.decision} type="decision" />}
                        </div>
                        <div className="text-[11px] text-slate-500 mt-1 flex items-center gap-3">
                          <span>Officer: {task.assignedOfficerId || 'Pending Assignment'}</span>
                          <span>•</span>
                          <span>Due: {formatDate(task.dueAt)}</span>
                        </div>
                        {task.comments && (
                          <div className="text-[11px] text-slate-600 italic mt-1 bg-slate-50 p-1.5 rounded">
                            "{task.comments}"
                          </div>
                        )}
                      </div>
                      <div className="text-right text-[11px] text-slate-400">
                        {task.completedAt ? `Completed: ${formatDate(task.completedAt)}` : 'In Progress'}
                      </div>
                    </div>
                  ))}
                </div>
              </>
            )}
          </CardContent>
        </Card>
      </div>}

      {/* Automated Eligibility Assessment Dossier */}
      {(isDemoDataMode || role !== 'BENEFICIARY') && assessment && (
        <Card className="border-slate-300">
          <CardHeader className="bg-slate-50/80 border-b border-slate-200">
            <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
              <div>
                <CardTitle className="text-base flex items-center gap-2">
                  <CheckCircle2 className="h-5 w-5 text-emerald-600" />
                  Automated Eligibility Assessment Report
                </CardTitle>
                <CardDescription className="text-xs">
                  Evaluated against Scheme ruleset v{assessment.schemeConfigVersion} on{' '}
                  {formatDateTime(assessment.assessedAt)}
                </CardDescription>
              </div>
              <div>
                <StatusBadge status={assessment.outcome} type="outcome" />
              </div>
            </div>
          </CardHeader>

          <CardContent className="space-y-6 pt-5">
            {/* Score Bar */}
            <div className="p-4 bg-slate-50 rounded-xl border border-slate-200">
              <div className="flex items-center justify-between mb-2">
                <span className="text-xs font-bold uppercase tracking-wider text-slate-700">
                  Normalized Eligibility Score
                </span>
                <span className="text-lg font-extrabold text-blue-700">
                  {Number(assessment.normalizedScore).toFixed(1)} / 100%
                </span>
              </div>
              <div className="w-full bg-slate-200 h-3 rounded-full overflow-hidden">
                <div
                  className={`h-full rounded-full transition-all ${
                    Number(assessment.normalizedScore) >= 60
                      ? 'bg-emerald-500'
                      : Number(assessment.normalizedScore) >= 40
                      ? 'bg-amber-500'
                      : 'bg-rose-500'
                  }`}
                  style={{ width: `${Math.min(100, Math.max(0, Number(assessment.normalizedScore)))}%` }}
                />
              </div>
              <div className="flex justify-between text-[11px] text-slate-500 mt-2 font-mono">
                <span>Total Score: {Number(assessment.totalScore).toFixed(1)} pts</span>
                <span>Max Possible: {Number(assessment.maxPossibleScore).toFixed(1)} pts</span>
              </div>
            </div>

            {/* Per-Criterion Breakdown Table */}
            <div>
              <h4 className="text-xs font-bold uppercase tracking-wider text-slate-700 mb-2">
                Per-Criterion Evaluation Results Breakdown
              </h4>
              {criterionResults.length === 0 ? (
                <p className="text-xs text-slate-400 italic">No criterion breakdown data parsed.</p>
              ) : (
                <div className="border border-slate-200 rounded-lg overflow-hidden text-xs">
                  <table className="w-full text-left text-slate-600">
                    <thead className="bg-slate-50 border-b border-slate-200 uppercase font-semibold text-slate-700">
                      <tr>
                        <th className="px-4 py-2.5">Criterion Identifier</th>
                        <th className="px-4 py-2.5 text-center">Outcome</th>
                        <th className="px-4 py-2.5 text-center">Score Awarded</th>
                        <th className="px-4 py-2.5">Evaluation Remarks</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {criterionResults.map((c, i) => (
                        <tr key={i} className="hover:bg-slate-50/50">
                          <td className="px-4 py-3 font-mono font-medium text-slate-900">
                            {c.criterionId}
                          </td>
                          <td className="px-4 py-3 text-center">
                            {c.passed ? (
                              <span className="inline-flex items-center gap-1 text-emerald-700 font-bold bg-emerald-50 px-2 py-0.5 rounded text-[11px]">
                                <CheckCircle2 className="h-3 w-3" /> PASSED
                              </span>
                            ) : (
                              <span className="inline-flex items-center gap-1 text-rose-700 font-bold bg-rose-50 px-2 py-0.5 rounded text-[11px]">
                                <XCircle className="h-3 w-3" /> FAILED
                              </span>
                            )}
                          </td>
                          <td className="px-4 py-3 text-center font-bold text-slate-800">
                            {c.score} / {c.maxScore} pts
                          </td>
                          <td className="px-4 py-3 text-slate-600">
                            {c.reason || 'Criteria condition met.'}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </CardContent>
        </Card>
      )}
    </div>
  )
}

interface ComplianceHistoryEntry { id: string; requirementId: string; action: string; at: string; evidenceDocumentId?: string; notes?: string }

function DocumentRequirement({item,busy,onSubmit,history}:{history: ComplianceHistoryEntry[];item:import('@/api/compliance').ComplianceItem;busy:boolean;onSubmit:(notes:string,file?:File,category?:string)=>void}) {
 const [notes,setNotes]=React.useState('')
 const [file,setFile]=React.useState<File|null>(null)
 const canSubmit=['PENDING','REJECTED','OVERDUE'].includes(item.status)
 return <div className="rounded-lg border border-slate-200 p-4"><div className="flex flex-wrap items-start justify-between gap-2"><div><p className="text-sm font-semibold text-slate-900">{item.title||item.requirementType.replace(/_/g,' ')}</p><p className="mt-1 text-xs text-slate-600">{item.description || 'Supporting document required'}</p><p className="mt-1 text-[11px] text-slate-500">Due {formatDate(item.dueDate)} · {item.mandatory?'Mandatory':'Optional'} · {item.status}</p>{item.submissionInstructions&&<p className="mt-1 text-xs text-slate-600">{item.submissionInstructions}</p>}{item.requiredDocumentTypes&&<p className="mt-1 text-xs font-medium text-slate-700">Required document: {item.requiredDocumentTypes}</p>}</div><StatusBadge status={item.status}/></div>{item.remarks&&<p className="mt-2 whitespace-pre-wrap break-words rounded bg-slate-50 p-2 text-xs text-slate-600">{item.remarks}</p>}{item.evidenceDocumentId&&<p className="mt-2 text-xs text-emerald-700">Evidence document linked to this submission.</p>}{history.length > 0 && <details className="mt-2 text-sm"><summary className="cursor-pointer text-blue-700">Submission history</summary><ul className="space-y-2 pt-2">{history.map(entry => <li key={entry.id}><span className="capitalize">{entry.action.replaceAll('_', ' ').toLowerCase()}</span> · {formatDateTime(entry.at)}{entry.notes && <p className="whitespace-pre-wrap">{entry.notes}</p>}{entry.evidenceDocumentId && <button className="block text-blue-700 underline" onClick={() => void applicationDocumentsApi.open(item.applicationId, entry.evidenceDocumentId!, 'compliance-evidence').catch(failure => window.alert(String(failure.message || failure)))}>Download submitted evidence</button>}</li>)}</ul></details>}{canSubmit&&<form className="mt-3 grid gap-2 md:grid-cols-3" onSubmit={e=>{e.preventDefault();if(notes.trim()&&(!item.requiredDocumentTypes||file)){const category=item.requiredDocumentTypes?.split(',')[0]?.trim()||'Compliance evidence';onSubmit(notes.trim(),file||undefined,category)}}}>{<input aria-label="Upload compliance evidence" type="file" accept=".pdf,.jpg,.jpeg,.png,.doc,.docx,.txt" onChange={e=>setFile(e.target.files?.[0]||null)} required={Boolean(item.requiredDocumentTypes)} className="rounded-md border border-slate-300 p-2 text-xs"/>}<input className="min-w-0 rounded-md border border-slate-300 px-3 py-2 text-xs" placeholder="Submission notes" value={notes} onChange={e=>setNotes(e.target.value)} required/><Button size="sm" isLoading={busy} disabled={busy||Boolean(item.requiredDocumentTypes&&!file)}>Submit for review</Button></form>}</div>
}

