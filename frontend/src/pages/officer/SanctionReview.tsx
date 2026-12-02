import { useState,useRef } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { apiClient } from '@/api/client'
import { verificationApi } from '@/api/verification'
import { Button } from '@/components/ui/Button'
import type { ApiResponse } from '@/types/api'
import type { TaskResponse } from '@/types/verification'

interface Order {
  recordedBy?:string; recordedAt?:string; existingPlan:boolean;
  orderReference: string; applicationReference: string; beneficiaryName: string; schemeName: string
  sanctionedAmount: number; sanctionedBy: string; sanctionedAt: string; remarks: string
  decision: string; resultingStatus: string; financeStatus: string; validatedBy?: string; validatedAt?: string
}
const decisions = {
  APPROVE: 'Issue sanction order', REJECT: 'Reject application', RETURN_FOR_CLARIFICATION: 'Return for clarification',
  REQUEST_ADDITIONAL_DOCUMENTS: 'Request additional documents', REQUEST_ADDITIONAL_VERIFICATION: 'Request additional verification',
  ESCALATE: 'Escalate for review',
}
type Decision = keyof typeof decisions
const field='mt-1 w-full rounded border border-slate-300 p-2'

export function SanctionReview({task,finance,onSaved}:{task:TaskResponse;finance:boolean;onSaved:()=>void}) {
  const path='/api/v1/officer/workspace/tasks/'+task.id
  const client=useQueryClient()
  const [decision,setDecision]=useState<Decision>('APPROVE')
  const [amount,setAmount]=useState('')
  const [reason,setReason]=useState('')
  const [beneficiaryInstructions, setBeneficiaryInstructions] = useState('')
  const [receipt,setReceipt]=useState('')
  const [source,setSource]=useState({reference:'',authority:'',date:''})
  const [printError,setPrintError]=useState('')
  const orderArticle=useRef<HTMLElement>(null)
  function printOrder() {
    if(!orderArticle.current) return
    const tab=window.open('', '_blank')
    if(!tab) {setPrintError('Allow pop-ups to print this order.');return}
    setPrintError('')
    tab.opener=null
    tab.document.title='Sanction order '+(order.data?.orderReference||'')
    tab.document.body.appendChild(orderArticle.current.cloneNode(true))
    const css=tab.document.createElement('style')
    css.textContent='@page{size:A4;margin:22mm}body{font:12pt/1.5 system-ui;color:#162033;margin:2rem}h3{border-bottom:2px solid #162033;padding-bottom:1rem}article{overflow-wrap:anywhere}'
    tab.document.head.appendChild(css)
    tab.focus()
    tab.print()
  }
  const order=useQuery({queryKey:['sanction-order',task.id],queryFn:async()=>
    (await apiClient.get<ApiResponse<Order|null>>(path+'/sanction-order')).data.data,refetchOnWindowFocus:false})
  const workflow=useQuery({queryKey:['case-verification-stages',task.applicationId],queryFn:()=>verificationApi.getWorkflow(task.applicationId)})
  const save=useMutation({
    mutationFn:async()=>{
      if(finance) {
        const result=await apiClient.post<ApiResponse<Order>>(path+'/financial-validation')
        if(result.data.data.existingPlan) return 'Historical order reconciled with the existing plan.'
        return 'Order '+result.data.data.orderReference+' validated and ready for disbursement.'
      }
      if(task.historicalOrderReview) {
        await apiClient.post(path+'/historical-order',{...source,amount,remarks:reason})
        return 'Original order recorded and sent for independent financial validation.'
      }
      const result=await apiClient.post<ApiResponse<string>>(path+'/sanction-decisions',{
        decision,reason:reason.trim(),beneficiaryInstructions,amount:decision==='APPROVE'?amount:null,
      })
      return 'Decision recorded · '+result.data.data.replace(/_/g,' ').toLowerCase()
    },
    onSuccess:message=>{
      setReceipt(message)
      void order.refetch()
      void workflow.refetch()
      void client.invalidateQueries({queryKey:['officer-dashboard-metrics']})
      void client.invalidateQueries({queryKey:['officer-dashboard-tasks']})
      onSaved()
    },
  })
  const current=order.data
  const open=task.status==='PENDING'||task.status==='ESCALATED'
  return <section className="space-y-4 rounded-lg border bg-white p-5">
    <h2 className="text-lg font-bold">{finance?'Financial validation':'Sanction determination'}</h2>
    {workflow.data && <ol className="space-y-1 text-sm">{workflow.data.tasks.map(t=>
      <li key={t.id}>{t.stage.replace(/_/g,' ')} · {t.decision || t.status}{t.comments && ' · '+t.comments}</li>)}</ol>}
    {workflow.error && <p role="alert">{workflow.error.message}</p>}
    {order.isLoading && <p>Loading sanction record…</p>}
    {order.error && <p role="alert" className="text-rose-700">{order.error.message}</p>}
    {current && <article ref={orderArticle} aria-label="Sanction order" className="space-y-2 rounded border-l-4 border-blue-800 bg-slate-50 p-4">
      <h3 className="font-bold">Sanction order · {current.orderReference}</h3>
      <p>{current.applicationReference} · {current.beneficiaryName} · {current.schemeName}</p>
      <p className="text-lg font-semibold">₹{current.sanctionedAmount.toLocaleString('en-IN')}</p>
      <p>{current.resultingStatus} · {current.sanctionedBy} · {new Date(current.sanctionedAt).toLocaleString()}</p>
      {current.recordedAt && <p>Historical order · recorded by {current.recordedBy} on {new Date(current.recordedAt).toLocaleDateString()}</p>}
      <p>{current.remarks}</p><p>{current.financeStatus.replace(/_/g,' ')} {current.validatedAt && ' · '+current.validatedBy+' · '+new Date(current.validatedAt).toLocaleString()}</p>
    </article>}
    {current && <Button variant="outline" onClick={printOrder}>Print / save PDF</Button>}
    {printError && <p role="alert">{printError}</p>}
    {order.isSuccess && open && !receipt && (finance ? current && !current.validatedAt &&
      <Button disabled={save.isPending} onClick={()=>save.mutate()}>Validate sanction order</Button> :
      <form className="grid gap-3 sm:grid-cols-2" onSubmit={e=>{e.preventDefault();save.mutate()}}>
        {task.historicalOrderReview ? <>
          <label>Original order reference<input className={field} required maxLength={150} value={source.reference} onChange={e=>setSource({...source,reference:e.target.value})}/></label>
          <label>Original issuing authority<input className={field} required maxLength={150} value={source.authority} onChange={e=>setSource({...source,authority:e.target.value})}/></label>
          <label>Original order date<input className={field} required type="date" value={source.date} onChange={e=>setSource({...source,date:e.target.value})}/></label>
        </> : <label>Decision<select className={field} value={decision} onChange={e=>setDecision(e.target.value as Decision)}>
          {Object.entries(decisions).map(([v,label])=><option key={v} value={v}>{label}</option>)}</select></label>}
        {decision==='APPROVE' && <label>Sanction amount (₹)<input className={field} inputMode="decimal" type="number" min="0.01" step="0.01" required value={amount} onChange={e=>setAmount(e.target.value)}/></label>}
        <label className="sm:col-span-2">Reasons and required next action<textarea className={field} minLength={8} maxLength={2000} required value={reason} onChange={e=>setReason(e.target.value)}/></label>
        {!task.historicalOrderReview && ['RETURN_FOR_CLARIFICATION','REQUEST_ADDITIONAL_DOCUMENTS','REQUEST_ADDITIONAL_VERIFICATION'].includes(decision) && <label className="sm:col-span-2">Instructions visible to the beneficiary<textarea className={field} maxLength={2000} value={beneficiaryInstructions} onChange={e=>setBeneficiaryInstructions(e.target.value)} /></label>}
        <Button type="submit" disabled={save.isPending || reason.trim().length<8}>{task.historicalOrderReview?"Record original order":decisions[decision]}</Button>
      </form>)}
    {receipt && <p role="status" className="text-green-800">{receipt}</p>}
    {save.error && <p role="alert" className="text-rose-700">{save.error.message}</p>}
  </section>
}
