import { apiClient } from './client'
import type { ApiResponse, PagedResponse } from '@/types/api'

export interface Utilization {
  id: string
  applicationId: string
  disbursementStageId?: string
  category?: string
  amountDisbursed: number
  amountUtilized: number
  utilizationPercentage: number
  stageApprovedAmount?: number
  stageRemainingBalance?: number
  stageApprovedPercentage?: number
  verificationStatus: string
  utilizationDate: string
  description?: string
  evidenceDocumentId?: string
  recordedBy?: string
  reviewedBy?: string
  reviewReason?: string
}

export const utilizationApi = {
  list: async (page: number, applicationId: string, status: string) =>
    (await apiClient.get<ApiResponse<PagedResponse<Utilization>>>('/api/v1/utilization', {
      params: { page, applicationId: applicationId || undefined, status: status || undefined },
    })).data.data,
  application: async (id: string) =>
    (await apiClient.get<ApiResponse<Utilization[]>>('/api/v1/applications/' + id + '/utilization')).data.data,
  submit: async (data: { applicationId: string; disbursementStageId: string; amountUtilized: string; utilizationDate: string; description: string; evidenceDocumentId?: string }) =>
    (await apiClient.post<ApiResponse<Utilization>>('/api/v1/utilization', data)).data.data,
  decide: async (id: string, approved: boolean, reason: string) =>
    (await apiClient.post<ApiResponse<Utilization>>('/api/v1/utilization/' + id + '/decision', { approved, reason })).data.data,
}
