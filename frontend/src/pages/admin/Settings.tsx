import { useQuery } from '@tanstack/react-query'
import { apiClient } from '@/api/client'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card'
import { useAuth } from '@/context/AuthContext'
import type { ApiResponse } from '@/types/api'

type Setting = { key: string; value: string; source: string }

export function Settings() {
  const { isDemoDataMode } = useAuth()
  const query = useQuery({
    queryKey: ['admin-configuration'], enabled: !isDemoDataMode,
    queryFn: async () => (await apiClient.get<ApiResponse<Setting[]>>('/api/v1/admin/operations/configuration')).data.data,
  })
  return <Card><CardHeader><CardTitle>System configuration</CardTitle></CardHeader><CardContent>
    {isDemoDataMode && <p>Switch to Backend Mode to view deployed settings.</p>}
    {query.isLoading && <p role="status">Loading configuration…</p>}
    {query.error && <p role="alert">{query.error.message}</p>}
    {query.data && <dl className="divide-y">{query.data.map(setting => <div className="grid gap-1 py-3 sm:grid-cols-3" key={setting.key}>
      <dt className="break-all font-medium">{setting.key}</dt>
      <dd>{setting.value}</dd><dd className="text-slate-600">{setting.source}</dd>
    </div>)}</dl>}
  </CardContent></Card>
}
