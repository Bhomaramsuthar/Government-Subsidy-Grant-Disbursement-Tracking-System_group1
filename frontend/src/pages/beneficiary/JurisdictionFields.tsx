import { useQuery } from '@tanstack/react-query'
import { apiClient, getErrorMessage } from '@/api/client'
import type { ApiResponse } from '@/types/api'

interface District { state: string; district: string }

export function JurisdictionFields({ state, district, onChange, allowSaved = false }: District & {
  onChange: (state: string, district: string) => void
  allowSaved?: boolean
}) {
  const directory = useQuery({
    queryKey: ['jurisdiction-directory'],
    queryFn: async () => (await apiClient.get<ApiResponse<District[]>>('/api/v1/jurisdictions')).data.data,
  })
  const states = [...new Set([...(allowSaved && state ? [state] : []), ...(directory.data ?? []).map(row => row.state)])]
  const districts = [...new Set([...(allowSaved && district ? [district] : []),
    ...(directory.data ?? []).filter(row => row.state === state).map(row => row.district)])]
  const field = 'mt-1 block w-full rounded-md border border-slate-300 bg-white p-2 text-sm'

  return <div className="grid gap-3 sm:grid-cols-2">
    <label className="text-sm font-medium">State or union territory
      <select className={field} name="state" required aria-disabled={states.length === 0} value={state} onChange={event => onChange(event.target.value, '')}>
        <option value="">Select state</option>{states.map(value => <option key={value}>{value}</option>)}
      </select>
    </label>
    <label className="text-sm font-medium">District
      <select className={field} name="district" required aria-disabled={!state || districts.length === 0} value={district} onChange={event => onChange(state, event.target.value)}>
        <option value="">{state ? "Select district" : "Select a state first"}</option>{districts.map(value => <option key={value}>{value}</option>)}
      </select>
    </label>
    {directory.isPending && <p role="status" className="text-sm">Loading jurisdictions…</p>}
    {directory.isError && <p role="alert" className="text-sm text-rose-700">{getErrorMessage(directory.error)}</p>}
    {directory.data?.length === 0 && <p role="status" className="text-sm">The jurisdiction directory has yet to be configured.</p>}
  </div>
}
