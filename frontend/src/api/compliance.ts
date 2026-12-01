import { apiClient } from './client'
import type { ApiResponse } from '@/types/api'
export interface ComplianceItem { id:string; applicationId:string; stageId?:string; requirementType:string; description?:string; dueDate:string; status:string; mandatory:boolean; remarks?:string; submittedAt?:string; verifiedAt?:string }
export const complianceApi = {
 listByApplication: async (id:string) => (await apiClient.get<ApiResponse<ComplianceItem[]>>(`/api/v1/applications/${id}/compliance`)).data.data,
 submit: async (id:string, submittedBy:string, remarks:string) => (await apiClient.post<ApiResponse<ComplianceItem>>(`/api/v1/compliance/${id}/submit`,{submittedBy,remarks})).data.data,
}
