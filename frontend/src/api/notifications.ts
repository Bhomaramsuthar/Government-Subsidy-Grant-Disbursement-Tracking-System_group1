import { apiClient } from './client'
import type { ApiResponse } from '@/types/api'

export interface BeneficiaryNotification { id:string; applicationId:string; beneficiaryId:string; templateCode:string; messageBody:string; status:string; createdAt:string; sentAt?:string; failureReason?:string }
export const notificationsApi={
  list:async(applicationId:string)=> (await apiClient.get<ApiResponse<BeneficiaryNotification[]>>('/api/v1/notifications',{params:{applicationId}})).data.data,
}
