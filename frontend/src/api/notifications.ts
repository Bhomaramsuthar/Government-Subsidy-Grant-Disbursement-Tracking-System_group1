import { apiClient } from './client'
import type { ApiResponse, PagedResponse } from '@/types/api'

export interface BeneficiaryNotification { id:string; applicationId:string; templateCode:string; messageBody:string; status:string; createdAt:string; readAt?:string; failureReason?:string }
export interface InboxNotice {
  id: string
  eventType: string
  message: string
  severity: string
  actionUrl: string | null
  createdAt: string
  read: boolean
}

export const notificationsApi={
  list:async(applicationId?:string)=> (await apiClient.get<ApiResponse<BeneficiaryNotification[]>>('/api/v1/notifications',{params:{applicationId}})).data.data,
  markRead: async (id: string) => (await apiClient.patch<ApiResponse<BeneficiaryNotification>>('/api/v1/notifications/' + id + '/read')).data.data,
  inbox: async (page: number, unread: boolean, category?: string, size = 20) =>
    (await apiClient.get<ApiResponse<PagedResponse<InboxNotice>>>('/api/v1/notification-inbox', {
      params: { page, size, unread, category },
    })).data.data,
  unreadCount: async () =>
    (await apiClient.get<ApiResponse<number>>('/api/v1/notification-inbox/unread-count')).data.data,
  readInbox: async (id?: string) =>
    apiClient.patch('/api/v1/notification-inbox/' + (id ? id + '/read' : 'read-all')),
}
