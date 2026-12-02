import { useQuery } from '@tanstack/react-query'
import { apiClient, getErrorMessage } from '@/api/client'
import type { ApiResponse } from '@/types/api'
import { formatDateTime } from '@/lib/utils'
import { Card, CardHeader, CardContent, CardTitle } from '@/components/ui/Card'
import { LoadingSpinner } from '@/components/ui/LoadingSpinner'

export function ApplicationTimeline({ applicationId }: { applicationId: string }) {
  const timeline = useQuery({
    queryKey: ['beneficiary-timeline', applicationId],
    queryFn: async () => (await apiClient.get<ApiResponse<{
      eligibilityOutcome?: string
      events: { label: string; at: string }[]
    }>>('/api/v1/applications/' + applicationId + '/timeline')).data.data,
  })

  return <Card>
    <CardHeader><CardTitle>Application timeline</CardTitle></CardHeader>
    <CardContent className="space-y-3">
      {timeline.isPending && <LoadingSpinner />}
      {timeline.isError && <p role="alert">{getErrorMessage(timeline.error)}</p>}
      {timeline.data?.eligibilityOutcome && <p className="text-sm">Eligibility assessment <strong>{timeline.data.eligibilityOutcome.replaceAll('_', ' ').toLowerCase()}</strong></p>}
      {timeline.data?.events.length === 0 && <p className="text-sm">No activity has been recorded yet.</p>}
      <ol className="space-y-3 border-l border-slate-200 pl-4">
        {timeline.data?.events.map(event => <li key={event.at + event.label}>
          <p className="text-sm font-semibold capitalize">{event.label.replaceAll('_', ' ').toLowerCase()}</p>
          <time className="text-xs text-slate-600" dateTime={event.at}>{formatDateTime(event.at)}</time>
        </li>)}
      </ol>
    </CardContent>
  </Card>
}
