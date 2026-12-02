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
  documentGroupId:string;sha256:string;versionNumber:number;currentVersion:boolean;replaceable?:boolean;reviewStatus:string;reviewedBy?:string;reviewedAt?:string;rejectionReason?:string
}

export const applicationDocumentsApi = {
  list: async (applicationId: string): Promise<ApplicationDocument[]> =>
    (await apiClient.get<ApiResponse<ApplicationDocument[]>>(`/api/v1/applications/${applicationId}/documents`)).data.data,
  upload: async (applicationId: string, beneficiaryId: string, file: File, documentType: string, notes: string, progress?: (percent: number) => void) => {
    const body = new FormData()
    body.append('beneficiaryId', beneficiaryId)
    body.append('file', file)
    body.append('documentType', documentType)
    body.append('notes', notes)
    return (await apiClient.post<ApiResponse<ApplicationDocument>>(`/api/v1/applications/${applicationId}/documents`, body, {
      headers: { 'Content-Type': 'multipart/form-data' }, timeout: 60000,
      onUploadProgress: progress ? event => { if (event.total) progress(Math.round(event.loaded * 100 / event.total)) } : undefined,
    })).data.data
  },
  contentUrl: (applicationId: string, documentId: string) =>
    `${import.meta.env.VITE_API_BASE_URL || ''}/api/v1/applications/${applicationId}/documents/${documentId}/content`,
  versions:async(applicationId:string,documentId:string)=>(await apiClient.get<ApiResponse<ApplicationDocument[]>>(`/api/v1/applications/${applicationId}/documents/${documentId}/versions`)).data.data,
  replace:async(applicationId:string,documentId:string,file:File,documentType:string,notes:string,progress?:(percent:number)=>void)=>{const body=new FormData();body.append('file',file);body.append('documentType',documentType);body.append('notes',notes);return (await apiClient.post<ApiResponse<ApplicationDocument>>(`/api/v1/applications/${applicationId}/documents/${documentId}/versions`,body,{headers:{'Content-Type':'multipart/form-data'},timeout:60000,onUploadProgress:progress?event=>{if(event.total)progress(Math.round(event.loaded*100/event.total))}:undefined})).data.data},
  review:async(applicationId:string,documentId:string,status:string,reason:string)=>(await apiClient.post<ApiResponse<ApplicationDocument>>(`/api/v1/applications/${applicationId}/documents/${documentId}/review`,{status,reason})).data.data,
  reviewHistory:async(applicationId:string,documentId:string)=>(await apiClient.get<ApiResponse<Array<{id:string;actorId:string;actorRole:string;status:string;reason:string;recordedAt:string;documentVersion:number}>>>(`/api/v1/applications/${applicationId}/documents/${documentId}/review-history`)).data.data,
  open: async (applicationId:string,documentId:string,fileName:string) => {
    const response=await apiClient.get<Blob>(`/api/v1/applications/${applicationId}/documents/${documentId}/content`,{responseType:'blob'})
    const url=URL.createObjectURL(response.data)
    const opened=window.open(url,'_blank','noopener,noreferrer')
    if(!opened){const anchor=document.createElement('a');anchor.href=url;anchor.download=fileName;anchor.click()}
    window.setTimeout(()=>URL.revokeObjectURL(url),60_000)
  },
}
