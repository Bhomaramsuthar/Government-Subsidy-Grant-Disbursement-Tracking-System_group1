import { apiClient } from './client'
import type { ApiResponse } from '@/types/api'

export interface ApplicationDocument {
  id: string
  applicationId: string
  documentType: string
  fileName: string
  contentType: string
  fileSize: number
  notes?: string
  uploadedAt: string
}

export const applicationDocumentsApi = {
  list: async (applicationId: string): Promise<ApplicationDocument[]> =>
    (await apiClient.get<ApiResponse<ApplicationDocument[]>>(`/api/v1/applications/${applicationId}/documents`)).data.data,
  upload: async (applicationId: string, beneficiaryId: string, file: File, documentType: string, notes: string) => {
    const body = new FormData()
    body.append('beneficiaryId', beneficiaryId)
    body.append('file', file)
    body.append('documentType', documentType)
    body.append('notes', notes)
    return (await apiClient.post<ApiResponse<ApplicationDocument>>(`/api/v1/applications/${applicationId}/documents`, body, {
      headers: { 'Content-Type': 'multipart/form-data' }, timeout: 60000,
    })).data.data
  },
  contentUrl: (applicationId: string, documentId: string) =>
    `${import.meta.env.VITE_API_BASE_URL || ''}/api/v1/applications/${applicationId}/documents/${documentId}/content`,
}
