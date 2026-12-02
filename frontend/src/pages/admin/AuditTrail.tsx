import React from 'react'
import {useQuery} from '@tanstack/react-query'
import {ClipboardList} from 'lucide-react'
import {complianceApi} from '@/api/compliance'
import {useAuth} from '@/context/AuthContext'
import {Card,CardContent,CardDescription,CardHeader,CardTitle} from '@/components/ui/Card'
import {LoadingSpinner} from '@/components/ui/LoadingSpinner'

export const AuditTrail:React.FC=()=>{
 const auth=useAuth();const events=useQuery({queryKey:['audit-events'],queryFn:()=>complianceApi.auditEvents(),enabled:!auth.isDemoDataMode,refetchInterval:30000})
 if(auth.isDemoDataMode)return <Card><CardContent className="p-8"><h1 className="text-xl font-bold">Operational audit trail</h1><p className="mt-2 text-sm text-slate-600">Connect the backend to inspect real append-only audit events. No sample audit history is fabricated.</p></CardContent></Card>
 if(events.isLoading)return <LoadingSpinner/>
 return <div className="space-y-5"><header><p className="text-xs font-bold uppercase tracking-[.18em] text-blue-700">Read-only oversight</p><h1 className="mt-1 text-2xl font-bold">Operational audit trail</h1><p className="mt-1 text-sm text-slate-600">Protected administrator/auditor view. Sensitive identifiers are redacted; event history is append-only.</p></header>{events.error&&<p role="alert" className="rounded border border-rose-200 bg-rose-50 p-3 text-sm text-rose-800">{events.error instanceof Error?events.error.message:'Audit events could not be loaded.'}</p>}<Card><CardHeader><CardTitle>Recent events</CardTitle><CardDescription>{events.data?.totalElements??0} events · page {((events.data?.page??0)+1)} of {events.data?.totalPages??0}</CardDescription></CardHeader><CardContent className="divide-y p-0">{events.data?.content.map(e=><article key={e.id} className="grid gap-2 p-4 md:grid-cols-[1fr_2fr]"><div><p className="text-sm font-bold">{e.action.replaceAll('_',' ')}</p><p className="text-xs text-slate-500">{e.actorRole} · {e.actorId} · {new Date(e.occurredAt).toLocaleString()}</p></div><div><p className="text-sm">{e.resourceType} · {e.resourceId}</p><p className="text-xs text-slate-600">{e.reason||e.safeDetails||e.outcome}</p><p className="mt-1 font-mono text-[10px] text-slate-400">Correlation {e.correlationId}</p></div></article>)}{!events.data?.content.length&&<p className="p-8 text-center text-sm text-slate-500"><ClipboardList className="mx-auto mb-2 h-5 w-5"/>No audit events have been recorded.</p>}</CardContent></Card></div>
}
