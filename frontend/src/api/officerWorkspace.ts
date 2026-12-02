import { apiClient } from './client'
import type { ApiResponse, PagedResponse } from '@/types/api'
import type { TaskResponse } from '@/types/verification'

export type VisitStatus='SCHEDULED'|'COMPLETED'|'BENEFICIARY_UNAVAILABLE'|'RESCHEDULED'|'CANCELLED'
export type ChecklistResult='VERIFIED'|'NOT_VERIFIED'|'NEEDS_CLARIFICATION'|'NOT_APPLICABLE'
export type ReportOutcome='VERIFIED'|'REJECTED'|'NEEDS_CLARIFICATION'|'ADDITIONAL_DOCUMENT_REQUIRED'|'UNABLE_TO_VERIFY'|'ESCALATED'
export type DistrictAction='RECOMMEND_APPROVAL'|'RECOMMEND_REJECTION'|'RETURN_FOR_CLARIFICATION'|'REQUEST_ADDITIONAL_DOCUMENTS'|'REQUEST_FIELD_VERIFICATION'|'ESCALATE'
export interface WorkspaceDetail {
  task: TaskResponse; applicationReference: string; beneficiaryName: string; beneficiaryId: string; beneficiaryPhone: string; beneficiaryAddress: string; district: string; state: string
  schemeName: string; schemeDescription?: string; applicationStatus: string; requestedAmount: string; eligibilityScore?: string; eligibilityOutcome?: string; eligibilityDetails?: string
  documents: Array<{id:string;documentGroupId:string;versionNumber:number;currentVersion:boolean;sha256:string;reviewStatus:string;reviewedBy?:string;reviewedAt?:string;rejectionReason?:string;documentType:string;fileName:string;contentType:string;fileSize:number;notes?:string;uploadedAt:string}>
  evidence: Array<{id:string;taskId:string;officerId:string;evidenceType:string;fileName:string;contentType:string;fileSize:number;notes?:string;uploadedAt:string}>
  checklist: Array<{id:string;itemKey:string;requirementName:string;description?:string;instructions?:string;mandatory:boolean;result?:ChecklistResult;officerRemarks?:string;evidenceReference?:string;verifiedAt?:string}>
  visits: Array<{id:string;scheduledAt:string;location:string;status:VisitStatus;observations?:string;beneficiaryAvailable:boolean;documentsPhysicallyVerified:boolean;evidenceReferences?:string;followUpRequirements?:string;recordedAt?:string}>
  reports: Array<{id:string;version:number;outcome:ReportOutcome;findings:string;observations?:string;recommendation?:string;additionalInformationRequired?:string;submittedBy:string;submittedAt:string}>
  districtDecisions: Array<{id:string;action:DistrictAction;reason:string;reviewerOfficerId:string;recordedAt:string}>
  auditHistory: Array<{id:string;actorId:string;actorRole:string;action:string;reason?:string;outcome?:string;occurredAt:string}>
}
export interface WorkspaceQueueItem {taskId:string;applicationId:string;applicationReference:string;beneficiaryName:string;schemeName:string;district:string;state:string;stage:TaskResponse['stage'];status:TaskResponse['status'];assignedAt?:string;dueAt?:string;priority:string;requestedAmount?:number;eligibilityScore?:number;submittedAt?:string}
export interface OfficerDashboardMetrics {assignedApplications:number;pendingTasks:number;completedTasks:number;overdueTasks:number;escalatedTasks:number;reportsAwaitingDistrictReview:number;returnedForClarification:number;recommendedApproval:number;recommendedRejection:number;averageTurnaroundHours:number}
export interface OfficerNotification {id:string;eventType:string;message:string;applicationId:string;taskId:string;read:boolean;createdAt:string}

async function data<T>(promise:Promise<{data:ApiResponse<T>}>):Promise<T>{return (await promise).data.data}
export const officerWorkspaceApi={
  getDetail:(taskId:string)=>data(apiClient.get<ApiResponse<WorkspaceDetail>>(`/api/v1/officer/workspace/tasks/${taskId}`)),
  recordVisit:(taskId:string,body:{scheduledAt:string;location:string;status:VisitStatus;observations?:string;beneficiaryAvailable:boolean;documentsPhysicallyVerified:boolean;evidenceReferences?:string;followUpRequirements?:string})=>data(apiClient.post<ApiResponse<WorkspaceDetail['visits'][number]>>(`/api/v1/officer/workspace/tasks/${taskId}/visits`,body)),
  uploadEvidence:(taskId:string,file:File,evidenceType:string,notes:string)=>{const body=new FormData();body.append('file',file);body.append('evidenceType',evidenceType);body.append('notes',notes);return data(apiClient.post<ApiResponse<WorkspaceDetail['evidence'][number]>>(`/api/v1/officer/workspace/tasks/${taskId}/evidence`,body,{headers:{'Content-Type':'multipart/form-data'},timeout:60000}))},
  evidenceContentUrl:(taskId:string,evidenceId:string)=>`/api/v1/officer/workspace/tasks/${taskId}/evidence/${evidenceId}/content`,
  openEvidence:async(taskId:string,evidenceId:string,fileName:string)=>{const response=await apiClient.get<Blob>(`/api/v1/officer/workspace/tasks/${taskId}/evidence/${evidenceId}/content`,{responseType:'blob'});const url=URL.createObjectURL(response.data);const opened=window.open(url,'_blank','noopener,noreferrer');if(!opened){const anchor=document.createElement('a');anchor.href=url;anchor.download=fileName;anchor.click()}window.setTimeout(()=>URL.revokeObjectURL(url),60_000)},
  updateChecklist:(taskId:string,itemKey:string,body:{result:ChecklistResult;officerRemarks?:string;evidenceReference?:string})=>data(apiClient.put<ApiResponse<unknown>>(`/api/v1/officer/workspace/tasks/${taskId}/checklist/${encodeURIComponent(itemKey)}`,body)),
  submitReport:(taskId:string,body:{outcome:ReportOutcome;findings:string;observations?:string;documentVerificationResults?:string;evidenceReferences?:string;recommendation?:string;additionalInformationRequired?:string;officerDeclaration:boolean})=>data(apiClient.post<ApiResponse<unknown>>(`/api/v1/officer/workspace/tasks/${taskId}/reports`,body)),
  recordDistrictDecision:(taskId:string,body:{reportId:string;action:DistrictAction;reason:string})=>data(apiClient.post<ApiResponse<unknown>>(`/api/v1/officer/workspace/tasks/${taskId}/district-decisions`,body)),
  assign:(taskId:string,officerId:string,reason:string)=>data(apiClient.post<ApiResponse<TaskResponse>>(`/api/v1/verification/tasks/${taskId}/reassign`,null,{params:{officerId,reason}})),
  history:(taskId:string)=>data(apiClient.get<ApiResponse<WorkspaceDetail['auditHistory']>>(`/api/v1/officer/workspace/tasks/${taskId}/history`)),
  profiles:()=>data(apiClient.get<ApiResponse<Array<{officerId:string;displayName:string;officerType:string;stateCode:string;districtCode:string;active:boolean}>>>('/api/v1/admin/officer-profiles')),
  createProfile:(body:{officerId:string;displayName:string;officerType:string;stateCode:string;districtCode:string;blockCode?:string})=>data(apiClient.post<ApiResponse<unknown>>('/api/v1/admin/officer-profiles',body)),
  configureChecklist:(taskId:string,key:string,body:{requirementName:string;description?:string;instructions?:string;mandatory:boolean})=>data(apiClient.put<ApiResponse<unknown>>(`/api/v1/admin/verification/tasks/${taskId}/checklist/${encodeURIComponent(key)}`,body)),
  queue:(params:Record<string,string|number|undefined>)=>data(apiClient.get<ApiResponse<PagedResponse<WorkspaceQueueItem>>>('/api/v1/officer/workspace/tasks',{params})),
  dashboard:()=>data(apiClient.get<ApiResponse<OfficerDashboardMetrics>>('/api/v1/officer/workspace/dashboard')),
  inbox:()=>data(apiClient.get<ApiResponse<PagedResponse<OfficerNotification>>>('/api/v1/officer/notifications',{params:{page:0,size:10}})),
  markRead:(id:string)=>data(apiClient.patch<ApiResponse<OfficerNotification>>(`/api/v1/officer/notifications/${id}/read`)),
}
