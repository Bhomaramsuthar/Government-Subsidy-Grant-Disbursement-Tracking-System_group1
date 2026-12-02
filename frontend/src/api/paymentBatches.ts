import { apiClient } from './client'
import type { ApiResponse, PagedResponse } from '@/types/api'

export type StageStatus = 'SCHEDULED' | 'READY' | 'ON_HOLD' | 'PROCESSING' | 'DISBURSED' | 'FAILED' | 'CANCELLED'
export type BatchStatus = 'DRAFT' | 'VALIDATED' | 'PROCESSING' | 'PARTIALLY_PROCESSED' | 'PARTIALLY_FAILED' | 'COMPLETED' | 'FAILED' | 'CANCELLED'
export interface Stage { id: string; planId: string; stageNumber: number; stageName: string; amount: number; scheduledDate?: string; status: StageStatus; releasedAt?: string }
export interface Plan { id: string; applicationId: string; totalSanctionedAmount: number; planStatus: string; stages?: Stage[] }
export interface PaymentJob { id: string; stageId: string; applicationId: string; beneficiaryId: string; amount: number; status: string; attemptCount: number; transactionReference?: string; gatewayMessage?: string; processedAt?: string }
export interface PaymentBatch { id: string; batchReference: string; status: BatchStatus; totalAmount: number; paymentCount: number; successfulAmount?: number; failedAmount?: number; successfulPayments: number; failedPayments: number; createdAt: string; processedAt?: string; payments: PaymentJob[] }

async function data<T>(promise: Promise<{data: ApiResponse<T>}>): Promise<T> { return (await promise).data.data }
export interface EligibleApplication { id: string; referenceNumber: string; beneficiaryName: string; sanctionedAmount: number }
export interface StageEvent { action: string; actorId: string; outcome: string; reason?: string; occurredAt: string }

export const paymentBatchesApi = {
  eligible: (page: number) => data(apiClient.get<ApiResponse<PagedResponse<EligibleApplication>>>('/api/v1/disbursement-plans/eligible-applications', {params:{page}})),
  ready: (page: number) => data(apiClient.get<ApiResponse<PagedResponse<Stage>>>('/api/v1/disbursement-stages/ready', {params:{page}})),
  batchPage: (page: number) => data(apiClient.get<ApiResponse<PagedResponse<PaymentBatch>>>('/api/v1/payment-batches', {params:{page}})),
  stageHistory: (id: string, page: number) => data(apiClient.get<ApiResponse<PagedResponse<StageEvent>>>(`/api/v1/disbursement-stages/${id}/history`, {params:{page}})),
  editStage: (id: string, stageName: string, amount: string, scheduledDate: string) => data(apiClient.put<ApiResponse<Stage>>(`/api/v1/disbursement-stages/${id}`, {stageName, amount, scheduledDate})),
  cancelStage: (id: string) => data(apiClient.post<ApiResponse<Stage>>(`/api/v1/disbursement-stages/${id}/cancel`)),
  list: () => data(apiClient.get<ApiResponse<PaymentBatch[]>>('/api/v1/payment-batches')),
  create: (stageIds: string[]) => data(apiClient.post<ApiResponse<PaymentBatch>>('/api/v1/payment-batches', { stageIds })),
  validate: (id: string) => data(apiClient.post<ApiResponse<PaymentBatch>>(`/api/v1/payment-batches/${id}/validate`)),
  process: (id: string) => data(apiClient.post<ApiResponse<PaymentBatch>>(`/api/v1/payment-batches/${id}/process`)),
  retry: (jobId: string) => data(apiClient.post<ApiResponse<PaymentBatch>>(`/api/v1/payment-jobs/${jobId}/retry`)),
  getPlan: async (applicationId: string) => {
    const result = await apiClient.get<ApiResponse<Plan>>(`/api/v1/applications/${applicationId}/disbursement-plan`, {validateStatus: code => code === 404 || code === 200})
    return result.status === 404 ? null : result.data.data
  },
  createPlan: (applicationId: string) => data(apiClient.post<ApiResponse<Plan>>('/api/v1/disbursement-plans', { applicationId })),
  addStage: (planId: string, stageNumber: number, stageName: string, amount: string | number, scheduledDate?: string) => data(apiClient.post<ApiResponse<Stage>>(`/api/v1/disbursement-plans/${planId}/stages`, { stageNumber, stageName, amount, scheduledDate })),
  activatePlan: (id: string) => data(apiClient.post<ApiResponse<Plan>>(`/api/v1/disbursement-plans/${id}/activate`)),
  prepareStage: (id: string) => data(apiClient.post<ApiResponse<Stage>>(`/api/v1/disbursement-stages/${id}/prepare`)),
  createNextDisbursement: (planId: string, sanction: { amount: number; sanctionReference: string; reason: string; approvedBy: string }) => data(apiClient.post<ApiResponse<Plan>>(`/api/v1/disbursement-plans/${planId}/next-disbursement`, sanction)),
}
