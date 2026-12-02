import { useState } from 'react'
import { useQuery,useMutation,useQueryClient } from '@tanstack/react-query'
import { apiClient } from '@/api/client'
import type { ApiResponse,PagedResponse } from '@/types/api'
import { Button } from '@/components/ui/Button'

type CaseRow = {id:string;reference:string;beneficiary:string;started:boolean;hasPlan:boolean}
const base='/api/v1/admin/verification/historical-orders'
export function HistoricalOrders({officers,inspect}:{officers:[string,string][];inspect:(id:string)=>void}) {
  const [page,setPage]=useState(0),[selected,setSelected]=useState(''),[officer,setOfficer]=useState(''),[reason,setReason]=useState('')
  const client=useQueryClient()
  const rows=useQuery({queryKey:['historical-orders',page],queryFn:async()=>(await apiClient.get<ApiResponse<PagedResponse<CaseRow>>>(base,{params:{page}})).data.data})
  const refer=useMutation({mutationFn:()=>apiClient.post(base+'/'+selected+'/refer',{officerId:officer,reason}),
    onSuccess:()=>{inspect(selected);setSelected('');setReason('');void client.invalidateQueries({queryKey:['historical-orders']});void client.invalidateQueries({queryKey:['admin-workflow-inspect']})}})
  return <section className="space-y-3 rounded-lg border bg-white p-5"><h2 className="font-bold">Historical sanction orders</h2>
    <p className="text-sm text-slate-600">Refer an approved case to a sanctioning officer who can check the original order.</p>
    {rows.isLoading && <p>Loading historical approvals…</p>}{rows.error && <p role="alert">{rows.error.message}</p>}
    {rows.data?.content.length===0 && <p>No historical orders awaiting review.</p>}
    {rows.data?.content.some(row=>!row.started) && !officers.length && <p className="text-sm text-amber-800">No active sanctioning officer is available. Create the officer account in System Settings, then register its State Review profile under Officer profiles and jurisdiction.</p>}
    {rows.data?.content.map(row=><div key={row.id} className="flex items-center justify-between border-t py-2 text-sm"><span>{row.reference} · {row.beneficiary}<small className="block">{row.hasPlan?'Existing disbursement plan':'No disbursement plan'}</small></span>
      <Button size="sm" disabled={!row.started && !officers.length} onClick={()=>{if(row.started)inspect(row.id);else {setSelected(row.id);setReason('');setOfficer('')}}}>{row.started?'Inspect assignments':'Refer for review'}</Button></div>)}
    {selected && <form className="grid gap-3" onSubmit={e=>{e.preventDefault();refer.mutate()}}>
      <label>Sanctioning officer <select required value={officer} onChange={e=>setOfficer(e.target.value)}><option value="">Choose an officer</option>{officers.map(([id,name])=><option key={id} value={id}>{name}</option>)}</select></label>
      <label>Referral reason <input className="border p-2" required minLength={8} value={reason} onChange={e=>setReason(e.target.value)}/></label>
      <Button type="submit" disabled={refer.isPending}>Assign historical review</Button></form>}
    {refer.error && <p role="alert">{refer.error.message}</p>}
    {rows.data && rows.data.totalPages>1 && <div><Button disabled={!page} onClick={()=>setPage(page-1)}>Previous</Button><Button disabled={page+1>=rows.data.totalPages} onClick={()=>setPage(page+1)}>Next</Button></div>}
  </section>
}
