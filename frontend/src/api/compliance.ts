import { apiClient } from './client'
import type { ApiResponse } from '@/types/api'
import type { PagedResponse } from '@/types/api'
export interface ComplianceItem { id:string; applicationId:string; stageId?:string; stageName?:string; schemeId?:string; beneficiaryId?:string; evidenceDocumentId?:string; title?:string; submissionInstructions?:string; requiredDocumentTypes?:string; requirementType:string; description?:string; dueDate:string; status:string; mandatory:boolean; remarks?:string; submittedAt?:string; verifiedAt?:string }
export interface ComplianceFlag {
  id: string; applicationId: string; requirementId: string; severity: string; status: string
  dueDate?: string; daysOverdue?: number; reason?: string; resolutionDetails?: string
}
export const complianceApi = {
 monitoring: async () => (await apiClient.get<ApiResponse<{ outstanding:number; overdue:number; activeFlags:Record<string,number>; reminderCount:number; failedReminders:number; intervalMillis:number; remindersEnabled:boolean; regions:Array<{region:string|null;outstanding:number;overdue:number}> }>>('/api/v1/compliance/monitoring')).data.data,
 configureReminders: async (enabled:boolean) => (await apiClient.put<ApiResponse<boolean>>('/api/v1/compliance/reminder-settings',{enabled})).data.data,
 applicationFlags: async (id:string) => (await apiClient.get<ApiResponse<ComplianceFlag[]>>('/api/v1/applications/'+id+'/non-compliance')).data.data,
 startReview: async (id:string) => (await apiClient.post<ApiResponse<ComplianceItem>>('/api/v1/compliance/'+id+'/review')).data.data,
 escalate: async (id:string, reason:string) => (await apiClient.post<ApiResponse<ComplianceFlag>>('/api/v1/non-compliance/'+id+'/escalate',{reason})).data.data,
 listByApplication: async (id:string) => (await apiClient.get<ApiResponse<ComplianceItem[]>>(`/api/v1/applications/${id}/compliance`)).data.data,
 submit: async (id:string, remarks:string, documentId?:string) => (await apiClient.post<ApiResponse<ComplianceItem>>(`/api/v1/compliance/${id}/submit`,{remarks,documentId})).data.data,
 verify:async(id:string,approved:boolean,remarks:string)=>(await apiClient.post<ApiResponse<ComplianceItem>>(`/api/v1/compliance/${id}/verify`,{approved,remarks})).data.data,
 reminders:async(id:string)=>(await apiClient.get<ApiResponse<Array<{id:string;reminderType:string;scheduledDate:string;deliveryStatus:string;message:string}>>>(`/api/v1/compliance/${id}/reminders`)).data.data,
 allRequirements:async(page=0,size=50)=>(await apiClient.get<ApiResponse<PagedResponse<ComplianceItem>>>('/api/v1/compliance/requirements',{params:{page,size}})).data.data,
 flags:async(page=0,size=50)=>(await apiClient.get<ApiResponse<PagedResponse<any>>>('/api/v1/non-compliance',{params:{page,size}})).data.data,
 reminderLogs:async(page=0,size=50)=>(await apiClient.get<ApiResponse<PagedResponse<any>>>('/api/v1/compliance/reminder-logs',{params:{page,size}})).data.data,
 schemeRequirements:async(schemeId:string)=>(await apiClient.get<ApiResponse<Array<any>>>(`/api/v1/schemes/${schemeId}/compliance-requirements`)).data.data,
 configureScheme:async(schemeId:string,requirements:Array<any>)=>(await apiClient.put<ApiResponse<Array<any>>>(`/api/v1/schemes/${schemeId}/compliance-requirements`,{requirements})).data.data,
 resolveFlag:async(id:string,reason:string)=>(await apiClient.post<ApiResponse<any>>(`/api/v1/non-compliance/${id}/resolve`,{reason})).data.data,
 waive:async(id:string,reason:string)=>(await apiClient.post<ApiResponse<ComplianceItem>>(`/api/v1/compliance/${id}/waive`,{reason})).data.data,
 reviewQueue:async(page=0,size=25)=>(await apiClient.get<ApiResponse<PagedResponse<ComplianceItem>>>('/api/v1/compliance/review-queue',{params:{page,size}})).data.data,
 auditEvents:async(page=0,size=50,filters:Record<string,string>={})=>(await apiClient.get<ApiResponse<PagedResponse<any>>>('/api/v1/audit/events',{params:{page,size,...filters}})).data.data,
}
