import { apiClient } from './client'
import type { ApiResponse } from '@/types/api'

export interface Clarification {
  id: string
  action: string
  instructions: string
  requestedAt: string
  dueAt?: string
  status: string
  response?: string
  evidenceDocumentId?: string
  respondedAt?: string
}

export const clarificationsApi = {
  list: async (applicationId: string) =>
    (await apiClient.get<ApiResponse<Clarification[]>>('/api/v1/applications/' + applicationId + '/clarifications')).data.data,
  respond: async (applicationId: string, id: string, response: string, evidenceDocumentId?: string) =>
    (await apiClient.post<ApiResponse<Clarification>>('/api/v1/applications/' + applicationId + '/clarifications/' + id + '/response',
      { response, evidenceDocumentId })).data.data,
}
