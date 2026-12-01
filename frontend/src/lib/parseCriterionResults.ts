import type { CriterionResult } from '@/types/eligibility'

/** Backend versions may return criterion details as an array or an object keyed by criterion ID. */
export function parseCriterionResults(value?: string | null): CriterionResult[] {
  if (!value) return []
  try {
    const parsed: unknown = JSON.parse(value)
    if (Array.isArray(parsed)) return parsed as CriterionResult[]
    if (parsed && typeof parsed === 'object') {
      const record = parsed as Record<string, unknown>
      const nested = record.criteria ?? record.results ?? record.criterionResults ?? record.details
      if (Array.isArray(nested)) return nested as CriterionResult[]
      return Object.values(record).filter((item): item is CriterionResult =>
        Boolean(item && typeof item === 'object' && ('criterionId' in item || 'criterion' in item))
      )
    }
  } catch {
    return []
  }
  return []
}
