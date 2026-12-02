import { useId, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Link } from 'react-router-dom'
import { apiClient } from '@/api/client'
import { Button } from '@/components/ui/Button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card'
import { Input, Select } from '@/components/ui/Input'
import { useAuth } from '@/context/AuthContext'
import type { ApiResponse, PagedResponse } from '@/types/api'

const officerRoles = ['FIELD_OFFICER', 'FIELD_VERIFICATION_OFFICER', 'DISTRICT_OFFICER', 'SANCTIONING_OFFICER', 'FINANCE_OFFICER']
const statuses = ['ACTIVE', 'PENDING_ACTIVATION', 'SUSPENDED']
const availability = ['AVAILABLE', 'BUSY', 'ON_LEAVE', 'INACTIVE']
const url = '/api/v1/admin'
const label = (value: string) => value.replaceAll('_', ' ').toLowerCase().replace(/^./, c => c.toUpperCase())
const options = (values: string[]) => values.map(v => <option key={v} value={v}>{label(v)}</option>)
async function get<T>(path: string, params?: object) {
  return (await apiClient.get<ApiResponse<T>>(path, { params })).data.data
}

type State = { code: string; name: string }
type District = { id: string; districtCode: string; districtName: string; active: boolean }
type Account = {
  id: string; email: string; role: string; officerId: string | null; status: string
  displayName: string | null; mobile: string | null; designation: string | null; department: string | null
  availability: string | null; stateCode: string | null; districtCode: string | null
  supervisorId: string | null; effectiveFrom: string | null; effectiveUntil: string | null
}

export function JurisdictionSelector({ state, district, change, required = false }: {
  state: string; district: string; change: (state: string, district: string) => void; required?: boolean
}) {
  const id = useId()
  const states = useQuery({ queryKey: ['admin-states'], queryFn: () => get<State[]>(url + '/jurisdictions/states') })
  const districts = useQuery({
    queryKey: ['admin-districts', state],
    queryFn: () => get<District[]>(url + '/jurisdictions', { state }),
    enabled: !!state,
  })
  return <>
    <Select id={id + '-state'} label="State or territory" value={state} required={required} onChange={e => change(e.target.value, '')}>
      <option value="">{states.isLoading ? 'Loading states…' : states.data?.length ? 'Select state' : 'No states found'}</option>
      {states.data?.map(s => <option key={s.code} value={s.code}>{s.name}</option>)}
    </Select>
    <Select id={id + '-district'} label="District" value={district} required={required} disabled={!state || districts.isLoading} onChange={e => change(state, e.target.value)}>
      <option value="">{!state ? 'Select a state first' : districts.isLoading ? 'Loading districts…' : districts.data?.length ? 'Select district' : 'No active districts'}</option>
      {districts.data?.map(d => <option key={d.id} value={d.districtCode}>{d.districtName}</option>)}
    </Select>
    {(states.error || districts.error) && <p role="alert">{(states.error || districts.error)?.message}</p>}
  </>
}

function OfficerForm({ account, done }: { account?: Account; done: () => void }) {
  const [form, set] = useState(() => ({
    email: account?.email ?? '', officerId: account?.officerId ?? '', password: '',
    displayName: account?.displayName ?? '', role: account?.role ?? officerRoles[1],
    mobile: account?.mobile ?? '', designation: account?.designation ?? '', department: account?.department ?? '',
    stateCode: account?.stateCode ?? '', districtCode: account?.districtCode ?? '',
    supervisorId: account?.supervisorId ?? '', availability: account?.availability ?? 'AVAILABLE',
    effectiveFrom: account?.effectiveFrom ?? new Intl.DateTimeFormat('sv-SE', { timeZone: 'Asia/Kolkata' }).format(new Date()),
    effectiveUntil: account?.effectiveUntil ?? '',
    reason: '',
  }))
  const [supervisorSearch, searchSupervisor] = useState('')
  const [emailInvitation, setEmailInvitation] = useState(false)
  const supervisors = useQuery({
    queryKey: ['admin-supervisor', supervisorSearch, form.stateCode],
    enabled: !!form.stateCode && supervisorSearch.trim().length >= 2,
    queryFn: () => get<PagedResponse<Account>>(url + '/accounts', {
      search: supervisorSearch, state: form.stateCode, status: 'ACTIVE', size: 20,
    }),
  })
  const save = useMutation({
    mutationFn: async () => {
      const { email, officerId, password, ...fields } = form
      const profile = { ...fields, supervisorId: fields.supervisorId || null, effectiveUntil: fields.effectiveUntil || null }
      if (account) await apiClient.put(url + '/accounts/' + account.id + '/officer', profile)
      else await apiClient.post(url + '/accounts', { email, officerId, password: emailInvitation ? null : password, profile })
    },
    onSuccess: done,
  })
  function field(key: keyof typeof form) {
    return { value: form[key], onChange: (e: React.ChangeEvent<HTMLInputElement | HTMLSelectElement>) =>
      set(old => ({ ...old, [key]: e.target.value })) }
  }
  return <form className="grid gap-4 md:grid-cols-2" onSubmit={e => { e.preventDefault(); save.mutate() }}>
    {!account && <>
      <Input label="Email" type="email" required maxLength={254} autoComplete="off" {...field('email')} />
      <Input label="Staff ID" required pattern="[A-Za-z0-9_\-]+" maxLength={100} {...field('officerId')} />
      <label><input type="checkbox" checked={emailInvitation} onChange={e => setEmailInvitation(e.target.checked)} /> Email a password setup invitation</label>
      {!emailInvitation && <Input label="Initial password" type="password" minLength={12} maxLength={72} required autoComplete="new-password" {...field('password')} />}
    </>}
    <Input label="Full name" required maxLength={160} {...field('displayName')} />
    <Input label="Mobile" type="tel" maxLength={32} {...field('mobile')} />
    <Input label="Designation" maxLength={120} {...field('designation')} />
    <Input label="Department or office" maxLength={120} {...field('department')} />
    <Select label="Officer role" {...field('role')}>{options(officerRoles)}</Select>
    <JurisdictionSelector state={form.stateCode} district={form.districtCode} required change={(stateCode, districtCode) =>
      set(old => ({ ...old, stateCode, districtCode, supervisorId: '' }))} />
    <Input label="Find supervisor by name or staff ID" value={supervisorSearch} onChange={e => searchSupervisor(e.target.value)} />
    <Select label="Supervisor" {...field('supervisorId')}>
      <option value="">No supervisor</option>
      {form.supervisorId && !supervisors.data?.content.some(s => s.id === form.supervisorId) &&
        <option value={form.supervisorId}>Current selection</option>}
      {supervisors.data?.content.filter(s => s.id !== account?.id && s.officerId && officerRoles.includes(s.role))
        .map(s => <option key={s.id} value={s.id}>{s.displayName || s.officerId} · {label(s.role)}</option>)}
    </Select>
    {supervisors.isFetching && <p role="status">Searching for supervisors…</p>}
    {supervisors.error && <p role="alert">{supervisors.error.message}</p>}
    <Select label="Availability" {...field('availability')}>{options(availability)}</Select>
    <Input label="Effective date" type="date" required {...field('effectiveFrom')} />
    <Input label="Primary jurisdiction end date" type="date" min={form.effectiveFrom} {...field('effectiveUntil')} />
    <Input label="Reason for change" required minLength={8} maxLength={500} {...field('reason')} />
    {save.error && <p role="alert" className="text-red-700 md:col-span-2">{save.error.message}</p>}
    <div className="md:col-span-2"><Button type="submit" disabled={save.isPending}>{account ? 'Save officer' : 'Create pending account'}</Button></div>
  </form>
}

function AvailabilityForm({ account, done }: { account: Account; done: () => void }) {
  const [current, setCurrent] = useState(account.availability ?? 'AVAILABLE')
  const [reason, setReason] = useState('')
  const save = useMutation({
    mutationFn: () => apiClient.patch(url + '/accounts/' + account.id + '/availability', { availability: current, reason }),
    onSuccess: () => { setReason(''); done() },
  })
  return <form className="grid gap-3 sm:grid-cols-3 sm:items-end" onSubmit={e => { e.preventDefault(); save.mutate() }}>
    <Select label="Assignment availability" value={current} onChange={e => setCurrent(e.target.value)}>
      {options(availability)}
    </Select>
    <Input label="Availability reason" value={reason} required minLength={8} maxLength={500} onChange={e => setReason(e.target.value)} />
    <div><Button type="submit" disabled={save.isPending || current === account.availability}>Update availability</Button></div>
    {save.error && <p role="alert" className="text-red-700 sm:col-span-3">{save.error.message}</p>}
  </form>
}

export function AdminUsers() {
  const { isDemoDataMode, sessionUser } = useAuth()
  const client = useQueryClient()
  const [filter, setFilter] = useState({ search: '', role: '', status: '', availability: '', state: '', district: '', department: '', sort: 'email', overdue: false, assigned: false })
  const [page, setPage] = useState(0)
  const [selected, select] = useState<string>()
  const [creating, create] = useState(false)
  const [reason, reasonChange] = useState('')
  const [feedback, setFeedback] = useState('')
  const params = Object.fromEntries(Object.entries(filter).filter(([, value]) => value !== ''))
  const list = useQuery({
    queryKey: ['admin-accounts', params, page], enabled: !isDemoDataMode,
    queryFn: () => get<PagedResponse<Account>>(url + '/accounts', { ...params, page }),
  })
  const detail = useQuery({
    queryKey: ['admin-account', selected], enabled: !!selected && !isDemoDataMode,
    queryFn: () => get<Account>(url + '/accounts/' + selected),
  })
  const workload = useQuery({
    queryKey: ['admin-workload', selected], enabled: !!detail.data?.officerId && !isDemoDataMode,
    queryFn: () => get<Record<string, number>>(url + '/accounts/' + selected + '/workload'),
  })
  const history = useQuery({
    queryKey: ['admin-account-history', selected], enabled: !!selected && !isDemoDataMode,
    queryFn: () => get<PagedResponse<{ id: string; action: string; occurredAt: string; reason: string; safeDetails: string }>>('/api/v1/audit/USER_ACCOUNT/' + selected, { size: 10 }),
  })
  function refresh(message: string) {
    setFeedback(message)
    for (const key of ['admin-accounts', 'admin-account', 'admin-account-history', 'officer-profiles', 'officer-jurisdictions', 'admin-metrics']) {
      void client.invalidateQueries({ queryKey: [key] })
    }
  }
  const statusUpdate = useMutation({
    mutationFn: (status: string) => apiClient.patch(url + '/accounts/' + selected + '/status', { status, reason }),
    onSuccess: () => { reasonChange(''); refresh('Account status updated.') },
  })
  const invitation = useMutation({
    mutationFn: () => apiClient.post(url + '/accounts/' + selected + '/invitation', { reason }),
    onSuccess: () => { reasonChange(''); refresh('Password setup invitation queued.') },
  })
  function change(key: keyof typeof filter, value: string | boolean) {
    setFilter(old => ({ ...old, [key]: value }))
    setPage(0)
  }
  const row = detail.data
  if (isDemoDataMode) return <p>Switch to Backend Mode to manage accounts.</p>
  return <div className="space-y-5">
    <div className="flex flex-wrap items-center justify-between gap-3">
      <h1 className="text-2xl font-bold">Users and officers</h1>
      <Button onClick={() => { create(!creating); select(undefined) }}>{creating ? 'Close onboarding' : 'Onboard officer'}</Button>
    </div>
    {feedback && <p role="status" className="text-emerald-800">{feedback}</p>}
    {creating && <Card><CardHeader><CardTitle>Officer onboarding</CardTitle></CardHeader><CardContent>
      <OfficerForm done={() => { create(false); refresh('Officer created and awaiting activation.') }} />
    </CardContent></Card>}
    <Card><CardHeader><CardTitle>Account directory</CardTitle></CardHeader><CardContent className="space-y-4">
      <div className="grid gap-3 md:grid-cols-3">
        <Input label="Search email, staff ID or name" value={filter.search} onChange={e => change('search', e.target.value)} />
        <Select label="Role" value={filter.role} onChange={e => change('role', e.target.value)}>
          <option value="">All roles</option>{options([...officerRoles, 'ADMINISTRATOR', 'AUDITOR', 'BENEFICIARY'])}
        </Select>
        <Select label="Account status" value={filter.status} onChange={e => change('status', e.target.value)}>
          <option value="">All statuses</option>{options(statuses)}
        </Select>
        <JurisdictionSelector state={filter.state} district={filter.district} change={(state, district) => {
          setFilter(old => ({ ...old, state, district })); setPage(0)
        }} />
        <Select label="Availability" value={filter.availability} onChange={e => change('availability', e.target.value)}>
          <option value="">All availability</option>{options(availability)}
        </Select>
        <Input label="Department" value={filter.department} onChange={e => change('department', e.target.value)} />
        <Select label="Sort" value={filter.sort} onChange={e => change('sort', e.target.value)}>
          <option value="email">Email</option><option value="recent">Newest first</option>
        </Select>
        <label className="self-end"><input type="checkbox" checked={filter.overdue} onChange={e => change('overdue', e.target.checked)} /> Overdue cases only</label>
        <label className="self-end"><input type="checkbox" checked={filter.assigned} onChange={e => change('assigned', e.target.checked)} /> Officers with open cases</label>
      </div>
      {list.isFetching && <p role="status">Loading accounts…</p>}
      {list.error && <p role="alert">{list.error.message}</p>}
      {list.data?.content.length === 0 && <p>No accounts match these filters.</p>}
      {!!list.data?.content.length && <div className="overflow-x-auto"><table className="w-full text-left text-sm">
        <thead><tr>{['Account', 'Role', 'Status', 'Availability', 'District', ''].map((h, i) => <th scope="col" key={i} className="p-2">{h}</th>)}</tr></thead>
        <tbody>{list.data.content.map(a => <tr key={a.id} className="border-t">
          <td className="p-2">{a.displayName && <div className="font-medium">{a.displayName}</div>}{a.email}{a.officerId && <div>{a.officerId}</div>}</td>
          <td className="p-2">{label(a.role)}</td><td className="p-2">{label(a.status)}</td>
          <td className="p-2">{a.availability ? label(a.availability) : '—'}</td><td className="p-2">{a.districtCode || '—'}</td>
          <td className="p-2"><Button size="sm" variant="outline" onClick={() => { select(a.id); create(false); reasonChange(''); statusUpdate.reset() }}>Open</Button></td>
        </tr>)}</tbody>
      </table></div>}
      {list.data && <div className="flex items-center gap-3">
        <Button size="sm" variant="outline" disabled={!page} onClick={() => setPage(page - 1)}>Previous</Button>
        <span>{list.data.totalElements} accounts · Page {page + 1}</span>
        <Button size="sm" variant="outline" disabled={page + 1 >= list.data.totalPages} onClick={() => setPage(page + 1)}>Next</Button>
      </div>}
    </CardContent></Card>
    {detail.isFetching && <p role="status">Loading account…</p>}
    {detail.error && <p role="alert">{detail.error.message}</p>}
    {row && <Card><CardHeader><CardTitle>{row.displayName || row.email}</CardTitle></CardHeader><CardContent className="space-y-6">
      <p>{row.email} · {label(row.status)}</p>
      {row.id !== sessionUser?.id && <form className="flex flex-wrap items-end gap-3" onSubmit={e => {
        e.preventDefault()
        if (row.status !== 'ACTIVE' || window.confirm('Suspend this account and revoke its sessions?')) {
          statusUpdate.mutate(row.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE')
        }
      }}>
        <Input label="Reason for status change" required minLength={8} maxLength={500} value={reason} onChange={e => reasonChange(e.target.value)} />
        <Button type="submit" disabled={statusUpdate.isPending}>{row.status === 'ACTIVE' ? 'Suspend' : row.status === 'SUSPENDED' ? 'Reactivate' : 'Activate'}</Button>
        {row.status === 'PENDING_ACTIVATION' && row.officerId &&
          <Button type="button" variant="outline" disabled={invitation.isPending || reason.trim().length < 8}
            onClick={() => invitation.mutate()}>Email password setup invitation</Button>}
        {statusUpdate.error && <p role="alert">{statusUpdate.error.message}</p>}
        {invitation.error && <p role="alert">{invitation.error.message}</p>}
      </form>}
      {officerRoles.includes(row.role) && <>
        <div className="flex flex-wrap gap-4 text-sm">
          {workload.data && Object.entries(workload.data).map(([k, v]) => <span key={k}>{label(k)} <strong>{v}</strong></span>)}
          {workload.error && <p role="alert">{workload.error.message}</p>}
          <Link className="text-blue-700 underline" to="/admin/verification">Open case assignments</Link>
        </div>
        {row.availability && <AvailabilityForm account={row} key={'availability-' + row.id + row.availability} done={() => refresh('Availability updated.')} />}
        <OfficerForm account={row} key={row.id + row.availability} done={() => refresh('Officer details updated.')} />
        <AdditionalJurisdictions account={row.id} key={'jurisdictions-' + row.id} />
      </>}
      <section><h2 className="font-semibold">Recent account activity</h2>
        {history.isLoading && <p>Loading activity…</p>}
        {history.error && <p role="alert">{history.error.message}</p>}
        {history.data?.content.length === 0 && <p>No account activity recorded.</p>}
        <ul className="divide-y">{history.data?.content.map(h => <li className="py-2 text-sm" key={h.id}>
          <strong>{label(h.action)}</strong> · {h.occurredAt?.replace('T', ' ')}<br />{h.safeDetails} {h.reason}
        </li>)}</ul>
      </section>
    </CardContent></Card>}
  </div>
}

export function AdminJurisdictions() {
  const { isDemoDataMode } = useAuth()
  const client = useQueryClient()
  const [state, setState] = useState('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [reason, setReason] = useState('')
  const [form, setForm] = useState({ stateCode: '', stateName: '', districtCode: '', districtName: '', reason: '' })
  const states = useQuery({ queryKey: ['admin-states'], queryFn: () => get<State[]>(url + '/jurisdictions/states'), enabled: !isDemoDataMode })
  const list = useQuery({
    queryKey: ['admin-district-register', state, search, page], enabled: !!state && !isDemoDataMode,
    queryFn: () => get<District[]>(url + '/jurisdictions', { state, search, page, size: 25, includeInactive: true }),
  })
  const mutation = useMutation({
    mutationFn: async (district?: District) => {
      if (district) await apiClient.patch(url + '/jurisdictions/' + district.id + '/active', { active: !district.active, reason })
      else await apiClient.post(url + '/jurisdictions', form)
    },
    onSuccess: () => {
      setReason('')
      for (const key of ['admin-states', 'admin-districts', 'admin-district-register']) void client.invalidateQueries({ queryKey: [key] })
    },
  })
  if (isDemoDataMode) return <p>Switch to Backend Mode to manage jurisdictions.</p>
  return <div className="space-y-5">
    <h1 className="text-2xl font-bold">Jurisdictions</h1>
    <Card><CardHeader><CardTitle>India · State and district directory</CardTitle></CardHeader><CardContent className="space-y-3">
      <div className="grid gap-3 md:grid-cols-3">
        <Select label="State or territory" value={state} onChange={e => { setState(e.target.value); setPage(0) }}>
          <option value="">{states.isLoading ? 'Loading states…' : 'Select a state'}</option>
          {states.data?.map(s => <option key={s.code} value={s.code}>{s.name}</option>)}
        </Select>
        <Input label="Search districts" value={search} onChange={e => { setSearch(e.target.value); setPage(0) }} />
        <Input label="Reason for status change" value={reason} maxLength={500} onChange={e => setReason(e.target.value)} />
      </div>
      {(states.error || list.error) && <p role="alert">{(states.error || list.error)?.message}</p>}
      {list.isFetching && <p role="status">Loading districts…</p>}
      {list.data?.length === 0 && <p>No districts match this search.</p>}
      <ul className="divide-y">{list.data?.map(d => <li key={d.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
        <span>{d.districtName} ({d.districtCode}) · {d.active ? 'Active' : 'Inactive'}</span>
        <Button size="sm" variant="outline" disabled={mutation.isPending || reason.trim().length < 8}
          onClick={() => { if (!d.active || window.confirm('Deactivate this district for new selections?')) mutation.mutate(d) }}>
          {d.active ? 'Deactivate' : 'Reactivate'}
        </Button>
      </li>)}</ul>
      {!!state && <div className="flex gap-3">
        <Button size="sm" variant="outline" disabled={!page} onClick={() => setPage(page - 1)}>Previous</Button>
        <Button size="sm" variant="outline" disabled={list.data?.length !== 25} onClick={() => setPage(page + 1)}>Next</Button>
      </div>}
    </CardContent></Card>
    <Card><CardHeader><CardTitle>Register district</CardTitle></CardHeader><CardContent>
      <form className="grid gap-3 md:grid-cols-2" onSubmit={(e: FormEvent) => { e.preventDefault(); mutation.mutate(undefined) }}>
        {(Object.keys(form) as (keyof typeof form)[]).map(key => <Input key={key}
          label={{ stateCode: 'State code', stateName: 'State name', districtCode: 'District code', districtName: 'District name', reason: 'Reason' }[key]}
          value={form[key]} minLength={key === 'reason' ? 8 : 1}
          maxLength={{ stateCode: 3, stateName: 100, districtCode: 8, districtName: 100, reason: 500 }[key]} required
          onChange={e => setForm(old => ({ ...old, [key]: e.target.value }))} />)}
        <div><Button type="submit" disabled={mutation.isPending}>Register district</Button></div>
      </form>
    </CardContent></Card>
    {mutation.error && <p role="alert" className="text-red-700">{mutation.error.message}</p>}
    {mutation.isSuccess && <p role="status">Jurisdiction saved.</p>}
    <LocalityRegister />
  </div>
}

type Locality = { id: string; kind: string; code: string; name: string; active: boolean }

function LocalityPicker({ district, path, onChange, includeInactive = false }: {
  district: string; path: Locality[]; onChange: (path: Locality[]) => void; includeInactive?: boolean
}) {
  const parent = path.at(-1)?.id
  const [page, setPage] = useState(0)
  const query = useQuery({
    queryKey: ['localities', district, parent, includeInactive, page],
    queryFn: () => get<Locality[]>(url + '/jurisdictions/' + district + '/localities', { parent, includeInactive, page }),
    enabled: !!district,
  })
  if (!district) return null
  return <div className="space-y-2">
    <div className="flex flex-wrap gap-2">
      <Button type="button" size="sm" variant="outline" onClick={() => { onChange([]); setPage(0) }}>District level</Button>
      {path.map((node, index) => <Button type="button" size="sm" variant="outline" key={node.id}
        onClick={() => { onChange(path.slice(0, index + 1)); setPage(0) }}>{node.name}</Button>)}
    </div>
    <Select label="Browse child jurisdictions" value="" onChange={e => {
      const child = query.data?.find(node => node.id === e.target.value)
      if (child) { onChange([...path, child]); setPage(0) }
    }}>
      <option value="">{query.isFetching ? 'Loading localities…' : query.data?.length ? 'Select a locality' : 'No child jurisdictions'}</option>
      {query.data?.map(node => <option key={node.id} value={node.id}>{node.name} · {label(node.kind)}{node.active ? '' : ' · Inactive'}</option>)}
    </Select>
    {query.error && <p role="alert">{query.error.message}</p>}
    {(page > 0 || query.data?.length === 100) && <div className="flex gap-2">
      <Button type="button" size="sm" disabled={!page} onClick={() => setPage(page - 1)}>Previous</Button>
      <Button type="button" size="sm" disabled={query.data?.length !== 100} onClick={() => setPage(page + 1)}>Next</Button>
    </div>}
  </div>
}

function DistrictPicker({ onChange }: { onChange: (district: string) => void }) {
  const [state, setState] = useState('')
  const [district, setDistrict] = useState('')
  const districts = useQuery({
    queryKey: ['admin-districts', state],
    queryFn: () => get<District[]>(url + '/jurisdictions', { state }),
    enabled: !!state,
  })
  return <JurisdictionSelector state={state} district={district} required change={(nextState, nextDistrict) => {
    setState(nextState)
    setDistrict(nextDistrict)
    onChange(districts.data?.find(d => d.districtCode === nextDistrict)?.id ?? '')
  }} />
}

function LocalityRegister() {
  const client = useQueryClient()
  const [district, setDistrict] = useState('')
  const [path, setPath] = useState<Locality[]>([])
  const [kind, setKind] = useState('SUB_DISTRICT')
  const [name, setName] = useState('')
  const [code, setCode] = useState('')
  const [reason, setReason] = useState('')
  const selected = path.at(-1)
  const save = useMutation({
    mutationFn: async (toggle: boolean) => {
      if (toggle && selected) await apiClient.patch(url + '/jurisdictions/localities/' + selected.id + '/active', { active: !selected.active, reason })
      else await apiClient.post(url + '/jurisdictions/' + district + '/localities', { parentId: selected?.id, kind, name, code, reason })
    },
    onSuccess: (_, toggle) => {
      if (toggle) setPath(path.slice(0, -1))
      setReason('')
      setName('')
      setCode('')
      void client.invalidateQueries({ queryKey: ['localities'] })
    },
  })
  return <Card><CardHeader><CardTitle>Local jurisdiction register</CardTitle></CardHeader><CardContent>
    <form className="space-y-3" onSubmit={e => { e.preventDefault(); save.mutate(false) }}>
      <DistrictPicker onChange={id => { setDistrict(id); setPath([]) }} />
      <LocalityPicker key={district} district={district} path={path} onChange={setPath} includeInactive />
      {selected && <p>{selected.name} · {selected.code} · {selected.active ? 'Active' : 'Inactive'}</p>}
      <div className="grid gap-3 sm:grid-cols-2">
        <Select label="Locality type" value={kind} onChange={e => setKind(e.target.value)}>
          {options(['SUB_DISTRICT','BLOCK','LOCAL_BODY','CITY','VILLAGE','WARD'])}
        </Select>
        <Input label="Locality code" value={code} maxLength={32} required onChange={e => setCode(e.target.value)} />
        <Input label="Locality name" value={name} maxLength={100} required onChange={e => setName(e.target.value)} />
        <Input label="Locality change reason" value={reason} minLength={8} maxLength={500} required onChange={e => setReason(e.target.value)} />
      </div>
      <div className="flex gap-3">
        <Button type="submit" disabled={!district || save.isPending}>Register child locality</Button>
        {selected && <Button type="button" variant="outline" disabled={reason.trim().length < 8 || save.isPending}
          onClick={() => { if (!selected.active || window.confirm('Deactivate this locality?')) save.mutate(true) }}>
          {selected.active ? 'Deactivate locality' : 'Activate locality'}
        </Button>}
      </div>
      {save.error && <p role="alert">{save.error.message}</p>}
      {save.isSuccess && <p role="status">Locality saved.</p>}
    </form>
  </CardContent></Card>
}

type Assignment = { id: string; state: string; district: string; locality: string | null; effectiveFrom: string; effectiveUntil: string | null; status: string; reason: string; primaryAssignment: boolean }

function AdditionalJurisdictions({ account }: { account: string }) {
  const client = useQueryClient()
  const [district, setDistrict] = useState('')
  const [path, setPath] = useState<Locality[]>([])
  const [from, setFrom] = useState('')
  const [until, setUntil] = useState('')
  const [reason, setReason] = useState('')
  const [page, setPage] = useState(0)
  const [ending, setEnding] = useState('')
  const endpoint = url + '/accounts/' + account + '/jurisdictions'
  const history = useQuery({ queryKey: ['officer-jurisdictions', account, page], queryFn: () => get<Assignment[]>(endpoint, { page }) })
  const save = useMutation({
    mutationFn: async () => {
      if (ending) await apiClient.patch(endpoint + '/' + ending + '/end', { date: until, reason })
      else await apiClient.post(endpoint, { districtId: district, localityId: path.at(-1)?.id, effectiveFrom: from, effectiveUntil: until || null, reason })
    },
    onSuccess: () => {
      setEnding('')
      setUntil('')
      setReason('')
      setPage(0)
      for (const key of ['officer-jurisdictions', 'officer-profiles', 'admin-metrics']) void client.invalidateQueries({ queryKey: [key] })
    },
  })
  return <section className="space-y-3">
    <h2 className="font-semibold">Jurisdiction assignment history</h2>
    {history.isLoading && <p role="status">Loading assignment history…</p>}
    {history.error && <p role="alert">{history.error.message}</p>}
    {history.data?.length === 0 && <p>No recorded assignments.</p>}
    <ul className="divide-y">{history.data?.map(entry => <li key={entry.id} className="flex flex-wrap items-center justify-between gap-2 py-2">
      <div><p>{entry.state} / {entry.district}{entry.locality && ' / ' + entry.locality}</p>
        <p className="text-sm text-slate-600">{entry.primaryAssignment ? 'Primary' : 'Additional'} · {entry.effectiveFrom} – {entry.effectiveUntil || 'Open-ended'} · {label(entry.status)} · {entry.reason}</p></div>
      {!entry.primaryAssignment && entry.status !== 'ENDED' && <Button size="sm" variant="outline" onClick={() => { setEnding(entry.id); setUntil(''); setReason('') }}>Set end date</Button>}
    </li>)}</ul>
    {(page > 0 || history.data?.length === 25) && <div className="flex gap-2">
      <Button size="sm" disabled={!page} onClick={() => setPage(page - 1)}>Previous</Button>
      <Button size="sm" disabled={history.data?.length !== 25} onClick={() => setPage(page + 1)}>Next</Button>
    </div>}
    <form className="space-y-3" onSubmit={e => { e.preventDefault(); save.mutate() }}>
      {!ending && <>
        <DistrictPicker onChange={id => { setDistrict(id); setPath([]) }} />
        <LocalityPicker key={district} district={district} path={path} onChange={setPath} />
        <Input label="Assignment start date" type="date" value={from} required onChange={e => setFrom(e.target.value)} />
      </>}
      <Input label="Assignment end date" type="date" value={until} required={!!ending} onChange={e => setUntil(e.target.value)} />
      <Input label="Assignment reason" value={reason} required minLength={8} maxLength={500} onChange={e => setReason(e.target.value)} />
      <div className="flex gap-3">
        <Button type="submit" disabled={(!ending && !district) || save.isPending}>{ending ? 'Save end date' : 'Add assignment'}</Button>
        {ending && <Button type="button" variant="outline" onClick={() => { setEnding(''); setUntil('') }}>Cancel</Button>}
      </div>
      {save.error && <p role="alert">{save.error.message}</p>}
      {save.isSuccess && <p role="status">Assignment saved.</p>}
    </form>
  </section>
}

export function CaseLocalityForm({ application }: { application: string }) {
  const client = useQueryClient()
  const [district, setDistrict] = useState('')
  const [path, setPath] = useState<Locality[]>([])
  const [reason, setReason] = useState('')
  const endpoint = url + '/verification/applications/' + application + '/locality'
  const current = useQuery({ queryKey: ['case-locality', application], queryFn: () => get<Locality[]>(endpoint) })
  const save = useMutation({
    mutationFn: () => apiClient.put(endpoint, { localityId: path.at(-1)?.id, reason }),
    onSuccess: () => { setReason(''); void client.invalidateQueries({ queryKey: ['case-locality', application] }) },
  })
  return <details className="border-t pt-3">
    <summary className="cursor-pointer font-medium">Case locality {current.data?.[0] && '· ' + current.data[0].name}</summary>
    <form className="space-y-3 pt-3" onSubmit={e => { e.preventDefault(); save.mutate() }}>
      {current.error && <p role="alert">{current.error.message}</p>}
      <DistrictPicker onChange={id => { setDistrict(id); setPath([]) }} />
      <LocalityPicker key={district} district={district} path={path} onChange={setPath} />
      <Input label="Case locality reason" value={reason} required minLength={8} maxLength={500} onChange={e => setReason(e.target.value)} />
      <Button type="submit" disabled={!path.length || save.isPending}>Save case locality</Button>
      {save.error && <p role="alert">{save.error.message}</p>}
      {save.isSuccess && <p role="status">Case locality saved.</p>}
    </form>
  </details>
}
