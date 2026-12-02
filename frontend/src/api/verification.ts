import { apiClient } from './client'
import type { ApiResponse, PagedResponse } from '@/types/api'
import type {
  WorkflowResponse,
  TaskResponse,
  CreateWorkflowRequest,
  RecordDecisionRequest,
} from '@/types/verification'
import { DEMO_TASKS, DEMO_WORKFLOWS } from '@/lib/demoData'
import { officerWorkspaceApi } from './officerWorkspace'

function isDemoMode(): boolean {
  const saved = localStorage.getItem('sgdts_demo_data_mode')
  return saved !== null ? saved === 'true' : true
}

let localTasks = [...DEMO_TASKS]

export const verificationApi = {
  createWorkflow: async (data: CreateWorkflowRequest): Promise<WorkflowResponse> => {
    if (isDemoMode()) {
      return (
        DEMO_WORKFLOWS[data.applicationId] || {
          id: `demo-wf-${Date.now()}`,
          applicationId: data.applicationId,
          schemeId: data.schemeId,
          stages: ['INITIAL_REVIEW', 'FIELD_VERIFICATION', 'FINANCE_REVIEW'],
          currentStageIndex: 0,
          currentStageName: 'INITIAL_REVIEW',
          status: 'PENDING',
          createdAt: new Date().toISOString(),
          tasks: localTasks,
        }
      )
    }

    const res = await apiClient.post<ApiResponse<WorkflowResponse>>(
      '/api/v1/verification/workflows',
      data
    )
    return res.data.data
  },

  getWorkflow: async (applicationId: string): Promise<WorkflowResponse> => {
    if (isDemoMode()) {
      return (
        DEMO_WORKFLOWS[applicationId] || {
          id: `demo-wf-${applicationId}`,
          applicationId,
          schemeId: 'e1a2b3c4-0001-4000-8000-000000000001',
          stages: ['INITIAL_REVIEW', 'FIELD_VERIFICATION', 'FINANCE_REVIEW'],
          currentStageIndex: 1,
          currentStageName: 'FIELD_VERIFICATION',
          status: 'PENDING',
          createdAt: new Date().toISOString(),
          tasks: localTasks,
        }
      )
    }

    const res = await apiClient.get<ApiResponse<WorkflowResponse>>(
      `/api/v1/applications/${applicationId}/workflow`
    )
    return res.data.data
  },

  getPendingTasks: async (officerId: string, page = 0, size = 20, filters: Record<string,string|undefined> = {}): Promise<PagedResponse<TaskResponse>> => {
    if (isDemoMode()) {
      const filtered = localTasks.filter((t) => {
        if (t.assignedOfficerId && t.assignedOfficerId !== officerId) return false
        if (filters.status ? t.status !== filters.status : !['PENDING','ESCALATED'].includes(t.status)) return false
        if (filters.applicationRef && !`${t.applicationReference||t.applicationId}`.toLowerCase().includes(filters.applicationRef.toLowerCase())) return false
        if (filters.beneficiaryName && !(t.beneficiaryName||'').toLowerCase().includes(filters.beneficiaryName.toLowerCase())) return false
        if (filters.schemeName && !(t.schemeName||'').toLowerCase().includes(filters.schemeName.toLowerCase())) return false
        if (filters.location && !(t.district||'').toLowerCase().includes(filters.location.toLowerCase())) return false
        if (filters.priority && (filters.priority==='ESCALATED' ? t.status!=='ESCALATED' : filters.priority==='OVERDUE' ? !(t.dueAt&&new Date(t.dueAt)<new Date()) : t.status!=='PENDING')) return false
        if (filters.fromDate && t.createdAt < filters.fromDate) return false
        if (filters.toDate && t.createdAt > filters.toDate) return false
        if (filters.dueBefore && t.dueAt > filters.dueBefore) return false
        return true
      })
      return {
        content: filtered.slice(page * size, (page + 1) * size),
        page,
        size,
        totalElements: filtered.length,
        totalPages: Math.ceil(filtered.length / size),
      }
    }

    const pageData=await officerWorkspaceApi.queue({page,size,...filters})
    return {...pageData,content:pageData.content.map(t=>({id:t.taskId,workflowId:'',applicationId:t.applicationId,stage:t.stage,status:t.status,assignedOfficerId:undefined,assignedAt:t.assignedAt,dueAt:t.dueAt||'',completedAt:undefined,decision:undefined,comments:undefined,escalationLevel:t.status==='ESCALATED'?'LEVEL_1':'NONE',escalationHistory:[],createdAt:t.submittedAt||new Date().toISOString(),applicationReference:t.applicationReference,beneficiaryName:t.beneficiaryName,schemeName:t.schemeName,district:t.district,priority:t.priority,requestedAmount:t.requestedAmount,eligibilityScore:t.eligibilityScore,submittedAt:t.submittedAt}))}
  },

  getHistory: async (officerId: string, page = 0, size = 100): Promise<PagedResponse<TaskResponse>> => {
    if (isDemoMode()) {
      const sorted = localTasks.filter(t => t.assignedOfficerId === officerId).sort((a, b) => (b.completedAt || b.createdAt).localeCompare(a.completedAt || a.createdAt))
      return { content: sorted.slice(page * size, (page + 1) * size), page, size,
        totalElements: sorted.length, totalPages: Math.ceil(sorted.length / size) }
    }
    const res = await apiClient.get<ApiResponse<PagedResponse<TaskResponse>>>('/api/v1/verification/history', { params: { officerId, page, size } })
    return res.data.data
  },

  recordDecision: async (taskId: string, data: RecordDecisionRequest): Promise<TaskResponse> => {
    if (isDemoMode()) {
      const idx = localTasks.findIndex((t) => t.id === taskId)
      if (idx !== -1) {
        localTasks[idx] = {
          ...localTasks[idx],
          decision: data.decision,
          comments: data.comments,
          status: 'COMPLETED',
          completedAt: new Date().toISOString(),
        }
        return localTasks[idx]
      }
      throw new Error('Task not found')
    }

    const res = await apiClient.post<ApiResponse<TaskResponse>>(
      `/api/v1/verification/tasks/${taskId}/decisions`,
      data
    )
    return res.data.data
  },

  reassignTask: async (taskId: string, officerId: string, reason = 'Work reassigned by administrator after workload review'): Promise<TaskResponse> => {
    if (isDemoMode()) {
      const idx = localTasks.findIndex((t) => t.id === taskId)
      if (idx !== -1) {
        localTasks[idx] = {
          ...localTasks[idx],
          assignedOfficerId: officerId,
          assignedAt: new Date().toISOString(),
        }
        return localTasks[idx]
      }
      throw new Error('Task not found')
    }

    const res = await apiClient.post<ApiResponse<TaskResponse>>(
      `/api/v1/verification/tasks/${taskId}/reassign`,
      null,
      { params: { officerId, reason } }
    )
    return res.data.data
  },
}
