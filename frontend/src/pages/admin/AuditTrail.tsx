import React from 'react'
import {useQuery} from '@tanstack/react-query'
import {ClipboardList} from 'lucide-react'
import {complianceApi} from '@/api/compliance'
import {useAuth} from '@/context/AuthContext'
import {UtilizationWorkspace} from '@/pages/officer/UtilizationWorkspace'
import {Card,CardContent,CardDescription,CardHeader,CardTitle} from '@/components/ui/Card'
import {LoadingSpinner} from '@/components/ui/LoadingSpinner'

const fields = {
 from: 'From date', to: 'Through date', actorId: 'Actor', role: 'Role', action: 'Action',
 resourceType: 'Resource type', resourceId: 'Resource ID', outcome: 'Outcome', correlationId: 'Correlation ID',
}

export const AuditTrail:React.FC=()=>{
 const [page,setPage]=React.useState(0)
 const [filters,setFilters]=React.useState<Record<string,string>>({})
 const auth=useAuth();const events=useQuery({queryKey:['audit-events',auth.sessionUser?.id,page,filters],queryFn:()=>complianceApi.auditEvents(page,50,filters),enabled:!auth.isDemoDataMode,refetchInterval:30000})
 if(auth.isDemoDataMode)return <Card><CardContent className="p-8"><h1 className="text-xl font-bold">Operational audit trail</h1><p className="mt-2 text-sm text-slate-600">Connect the backend to inspect real append-only audit events. No sample audit history is fabricated.</p></CardContent></Card>
 const filterForm = <form className="grid gap-3 rounded-lg border bg-white p-4 sm:grid-cols-2 xl:grid-cols-3" onSubmit={event => {
   event.preventDefault()
   setFilters(Object.fromEntries([...new FormData(event.currentTarget)].map(([key,value]) => [key,String(value).trim()]).filter(([,value]) => value)))
   setPage(0)
 }} onReset={() => { setFilters({}); setPage(0) }}>
   {Object.entries(fields).map(([key,label]) => <label key={key} className="grid gap-1 text-sm">{label}
     <input name={key} type={key === 'from' || key === 'to' ? 'date' : 'text'} className="rounded border p-2" />
   </label>)}
   <div className="flex gap-2">
     <button type="submit" className="rounded bg-blue-700 px-3 py-2 text-sm font-medium text-white">Search</button>
     <button type="reset" className="rounded border px-3 py-2 text-sm">Clear</button>
   </div>
 </form>
 return <div className="space-y-5"><header><p className="text-xs font-bold uppercase tracking-[.18em] text-blue-700">Read-only oversight</p><h1 className="mt-1 text-2xl font-bold">Operational audit trail</h1><p className="mt-1 text-sm text-slate-600">Protected administrator/auditor view. Sensitive identifiers are redacted; event history is append-only.</p></header>{filterForm}{events.isLoading && <LoadingSpinner/>}{events.error&&<p role="alert" className="rounded border border-rose-200 bg-rose-50 p-3 text-sm text-rose-800">{events.error instanceof Error?events.error.message:'Audit events could not be loaded.'}</p>}<Card><CardHeader><CardTitle>Recent events</CardTitle><CardDescription>{events.data?.totalElements??0} events · page {((events.data?.page??0)+1)} of {events.data?.totalPages??0}</CardDescription></CardHeader><CardContent className="divide-y p-0">{events.data?.content.map(e=><article key={e.id} className="grid gap-2 p-4 md:grid-cols-[1fr_2fr]"><div><p className="text-sm font-bold">{e.action.replaceAll('_',' ')}</p><p className="text-xs text-slate-500">{e.actorRole} · {e.actorId} · {new Date(e.occurredAt).toLocaleString()}</p></div><div><p className="text-sm">{e.resourceType} · {e.resourceId}</p><p className="text-xs text-slate-600">{e.outcome}{e.reason && (" · " + e.reason)}{e.safeDetails && (" · " + e.safeDetails)}</p><p className="mt-1 font-mono text-[10px] text-slate-400">Correlation {e.correlationId}</p></div></article>)}{events.data?.content.length===0&&<p className="p-8 text-center text-sm text-slate-500"><ClipboardList className="mx-auto mb-2 h-5 w-5"/>No audit events have been recorded.</p>}</CardContent></Card>{events.data&&events.data.totalPages>1&&<div className="flex items-center gap-3">
 <button type="button" disabled={page===0} onClick={()=>setPage(page-1)}>Previous</button>
 <span>Page {page+1} of {events.data.totalPages}</span>
 <button type="button" disabled={page+1>=events.data.totalPages} onClick={()=>setPage(page+1)}>Next</button>
 </div>}<UtilizationWorkspace canDecide={false}/></div>
}
