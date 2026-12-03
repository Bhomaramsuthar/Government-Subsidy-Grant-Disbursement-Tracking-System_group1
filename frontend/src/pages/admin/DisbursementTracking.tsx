import { useState, type FormEvent, type ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { paymentBatchesApi as api, type EligibleApplication, type PaymentBatch, type Plan, type Stage } from '@/api/paymentBatches'
import { useAuth } from '@/context/AuthContext'
import { Button } from '@/components/ui/Button'
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/Card'
import { useToast } from '@/components/ui/Toast'
import { formatCurrency, formatDateTime } from '@/lib/utils'

type Run = (action: () => Promise<unknown>, message: string) => Promise<boolean>
const field = 'w-full rounded border border-slate-300 p-2 text-sm'

function Pages({page, total, change}:{page:number; total:number; change:(value:number)=>void}) {
  if (total < 2) return null
  return <nav aria-label="Result pages" className="mt-3 flex items-center gap-3 text-sm">
    <Button size="sm" variant="outline" disabled={!page} onClick={()=>change(page-1)}>Previous</Button>
    Page {page+1} of {total}
    <Button size="sm" variant="outline" disabled={page+1>=total} onClick={()=>change(page+1)}>Next</Button>
  </nav>
}

function Panel({title, children}:{title:string; children:ReactNode}) {
  return <Card><CardHeader><CardTitle>{title}</CardTitle></CardHeader><CardContent className="space-y-3">{children}</CardContent></Card>
}

export function DisbursementTracking() {
  const { isDemoDataMode, sessionUser } = useAuth()
  return <div className="space-y-5">
    <header><h1 className="text-2xl font-bold">Internal Simulated Payment Processing</h1>
      <p className="mt-1 text-sm text-slate-600">Schedule sanctioned tranches, check compliance, and record internal releases. No funds are transferred.</p></header>
    {isDemoDataMode ? <Panel title="Payment workspace"><p>Switch to backend mode and sign in as a finance officer to process a payment batch.</p></Panel> :
      <Workspace key={sessionUser?.id} finance={sessionUser?.role==='FINANCE_OFFICER'} identity={sessionUser?.id ?? ''}/>}
    {sessionUser?.role==='FINANCE_OFFICER' && <PracticeDisbursement/>}
  </div>
}

function PracticeDisbursement() {
  const [open,setOpen]=useState(false)
  const [description,setDescription]=useState('Water pump purchase')
  const [amount,setAmount]=useState('10000')
  const [receipt,setReceipt]=useState<{description:string;amount:number;reference:string}|null>(null)
  function create(event:FormEvent) {
    event.preventDefault()
    if (!description.trim() || !Number.isFinite(Number(amount)) || Number(amount)<=0 || Number(amount)>10000) return
    setReceipt({description:description.trim(),amount:Number(amount),reference:'PRACTICE-'+crypto.randomUUID().slice(0,8).toUpperCase()})
    setOpen(false)
  }
  return <Panel title="Practice disbursement">
    <p className="text-sm text-slate-600">Sample sanctioned grant of ₹10,000. Practice entries last until you leave this page and are separate from application and payment records.</p>
    {receipt && <p role="status"><strong>Practice disbursement created</strong> · {receipt.reference} · {receipt.description} · {formatCurrency(receipt.amount)}</p>}
    {open ? <form onSubmit={create} className="max-w-md space-y-3">
      <label className="block">Purpose<input className={field} value={description} required pattern=".*\S.*" onChange={e=>setDescription(e.target.value)}/></label>
      <label className="block">Amount (₹)<input className={field} type="number" min="0.01" max="10000" step="0.01" required value={amount} onChange={e=>setAmount(e.target.value)}/></label>
      <Button type="submit">Create practice disbursement</Button>
    </form> : <Button variant="outline" onClick={()=>setOpen(true)}>Start practice disbursement</Button>}
  </Panel>
}

function Workspace({finance,identity}:{finance:boolean;identity:string}) {
  const [appPage,setApps]=useState(0), [readyPage,setReady]=useState(0), [batchPage,setBatches]=useState(0)
  const [selected,setSelected]=useState<string[]>([])
  const [busy,setBusy]=useState(false)
  const client=useQueryClient(), toast=useToast()
  const prefix=['internal-payments',identity]
  const apps=useQuery({queryKey:[...prefix,'eligible',appPage],queryFn:()=>api.eligible(appPage),refetchInterval:30000})
  const ready=useQuery({queryKey:[...prefix,'ready',readyPage],queryFn:()=>api.ready(readyPage),refetchInterval:30000})
  const batches=useQuery({queryKey:[...prefix,'batches',batchPage],queryFn:()=>api.batchPage(batchPage),refetchInterval:30000})
  const run:Run=async(action,message)=>{
    setBusy(true)
    try {
      const result=await action()
      if (result && typeof result==='object' && 'failedPayments' in result && Number(result.failedPayments)>0)
        toast.error(`Batch recorded with ${result.failedPayments} failed payment(s). Review the job results.`)
      else toast.success(message)
      await client.invalidateQueries({queryKey:prefix})
      return true
    } catch(e) { toast.error(e instanceof Error?e.message:'Payment operation failed'); return false }
    finally { setBusy(false) }
  }
  return <>
    <Panel title="Finance-validated applications">
      {apps.isPending?'Loading applications…':apps.isError?<p role="alert">{apps.error.message}</p>:<>
        {!apps.data.content.length && <p>No finance-validated applications are available to this account.</p>}
        {apps.data.content.map(app=><ApplicationPlan key={app.id} app={app} identity={identity} finance={finance} busy={busy} run={run}/>)}
        <Pages page={appPage} total={apps.data.totalPages} change={setApps}/>
      </>}
    </Panel>
    <Panel title="Ready stages">
      {ready.isPending?'Checking ready stages…':ready.isError?<p role="alert">{ready.error.message}</p>:<>
        {!ready.data.content.length && <p>No unbatched stages are ready for payment.</p>}
        {ready.data.content.map(s=><label key={s.id} className="flex items-center gap-3 border-b py-2 text-sm">
          {finance&&<input type="checkbox" disabled={busy} checked={selected.includes(s.id)} onChange={e=>setSelected(e.target.checked?[...selected,s.id]:selected.filter(x=>x!==s.id))}/>}
          <span className="flex-1">{s.stageName} · {s.id.slice(0,8)}</span>{formatCurrency(s.amount)}
        </label>)}
        {finance&&<Button size="sm" disabled={busy||!selected.length} onClick={async()=>{
          if(await run(()=>api.create(selected),'Payment batch created')) {setSelected([]);setBatches(0);setReady(0)}
        }}>Create batch ({selected.length})</Button>}
        <Pages page={readyPage} total={ready.data.totalPages} change={p=>{setSelected([]);setReady(p)}}/>
      </>}
    </Panel>
    <Panel title="Payment batch history">
      {batches.isPending?'Loading batches…':batches.isError?<p role="alert">{batches.error.message}</p>:<>
        {!batches.data.content.length && <p>No payment batches have been created.</p>}
        {batches.data.content.map(b=><Batch key={b.id} batch={b} busy={busy} finance={finance} run={run}/>)}
        <Pages page={batchPage} total={batches.data.totalPages} change={setBatches}/>
      </>}
    </Panel>
  </>
}

interface Controls { finance:boolean; busy:boolean; run:Run }
function ApplicationPlan({app,identity,finance,busy,run}:Controls & {app:EligibleApplication;identity:string}) {
  const [open,setOpen]=useState(false)
  const query=useQuery({queryKey:['internal-payments',identity,'plan',app.id],queryFn:()=>api.getPlan(app.id),enabled:open,refetchInterval:open?30000:false})
  return <section className="rounded-lg border p-4">
    <div className="flex flex-wrap items-center justify-between gap-3"><div><strong>{app.beneficiaryName}</strong>
      <p className="text-sm text-slate-600">{app.referenceNumber} · Sanctioned {formatCurrency(app.sanctionedAmount)}</p></div>
      <Button size="sm" variant="outline" onClick={()=>setOpen(!open)}>{open?'Close plan':'View plan'}</Button></div>
    {open && <div className="mt-3">{query.isPending?'Loading plan…':query.isError?<p role="alert">{query.error.message}</p>:
      !query.data ? finance?<Button size="sm" disabled={busy} onClick={()=>run(()=>api.createPlan(app.id),'Draft plan created')}>Create plan</Button>:<p>No plan has been created.</p>:
        <Schedule plan={query.data} identity={identity} finance={finance} busy={busy} run={run}/>}</div>}
  </section>
}

function Schedule({plan,identity,finance,busy,run}:Controls & {plan:Plan;identity:string}) {
  const [edit,setEdit]=useState<Stage|null>(null)
  const [history,setHistory]=useState<string|null>(null), [page,setPage]=useState(0)
  const log=useQuery({queryKey:['internal-payments',identity,'history',history,page],queryFn:()=>api.stageHistory(history!,page),enabled:!!history})
  const stages=plan.stages??[], draft=plan.planStatus==='DRAFT'
  async function save(e:FormEvent<HTMLFormElement>) {
    e.preventDefault()
    const form=e.currentTarget, data=new FormData(form)
    const name=String(data.get('name')).trim(), amount=String(data.get('amount')), date=String(data.get('date'))
    const action=edit?()=>api.editStage(edit.id,name,amount,date):()=>api.addStage(plan.id,Math.max(0,...stages.map(s=>s.stageNumber))+1,name,amount,date)
    if(await run(action,edit?'Stage updated':'Stage added')) {form.reset();setEdit(null)}
  }
  return <div className="space-y-3">
    <p className="text-sm"><strong>{plan.planStatus}</strong> · {formatCurrency(plan.totalSanctionedAmount)} sanctioned</p>
    {stages.map(s=><div key={s.id} className="flex flex-wrap items-center gap-2 rounded bg-slate-50 p-3 text-sm">
      <span className="flex-1">{s.stageNumber}. {s.stageName} · {formatCurrency(s.amount)} · {s.scheduledDate??'Date required'}</span>
      <strong>{s.status}</strong>
      <Button size="sm" variant="outline" onClick={()=>{setHistory(history===s.id?null:s.id);setPage(0)}}>History</Button>
      {finance && s.status==='SCHEDULED' && <>
        <Button size="sm" variant="outline" disabled={busy} onClick={()=>setEdit(s)}>Edit</Button>
        {draft?<Button size="sm" variant="outline" disabled={busy} onClick={async()=>{
          if(window.confirm(`Cancel tranche ${s.stageNumber}?`) && await run(()=>api.cancelStage(s.id),'Stage cancelled'))setEdit(null)
        }}>Cancel stage</Button>:plan.planStatus==='ACTIVE'&&<Button size="sm" disabled={busy} onClick={()=>run(()=>api.prepareStage(s.id),'Compliance cleared. Stage is ready.')}>Check compliance & prepare</Button>}
      </>}
    </div>)}
    {history&&<div className="rounded border p-3 text-sm"><strong>Stage history · {stages.find(s=>s.id===history)?.stageName}</strong>
      {log.isPending?<p>Loading history…</p>:log.isError?<p role="alert">{log.error.message}</p>:<>
        {!log.data.content.length&&<p>No audit events recorded for this stage.</p>}
        {log.data.content.map((event,i)=><p key={i}>{formatDateTime(event.occurredAt)} · {event.action} · {event.outcome} · {event.actorId} {event.reason}</p>)}
        <Pages page={page} total={log.data.totalPages} change={setPage}/>
      </>}
    </div>}
    {finance&&(draft||edit)&&<form key={edit?.id??'new'} className="grid gap-2 sm:grid-cols-4" onSubmit={save}>
      <label className="text-xs">Stage name<input name="name" required className={field} readOnly={!draft} defaultValue={edit?.stageName}/></label>
      <label className="text-xs">Amount (₹)<input name="amount" required type="number" min="0.01" step="0.01" readOnly={!draft} className={field} defaultValue={edit?.amount}/></label>
      <label className="text-xs">Scheduled date<input name="date" required type="date" className={field} defaultValue={edit?.scheduledDate}/></label>
      <Button size="sm" disabled={busy}>{edit?'Save changes':'Add stage'}</Button>
      {edit&&<Button type="button" size="sm" variant="outline" onClick={()=>setEdit(null)}>Discard changes</Button>}
    </form>}
    {finance&&draft&&<Button size="sm" disabled={busy||!stages.some(s=>s.status!=='CANCELLED')} onClick={()=>{
      if(window.confirm('Activate this schedule and lock the tranche amounts?')) void run(()=>api.activatePlan(plan.id),'Plan activated')
    }}>Activate plan</Button>}
  </div>
}

function Batch({batch,busy,finance,run}:Controls & {batch:PaymentBatch}) {
  return <article className="space-y-2 rounded-lg border p-4 text-sm">
    <strong className="break-all">{batch.batchReference}</strong>
    <p>{batch.status.replaceAll('_',' ')} · {batch.paymentCount} jobs · {formatCurrency(batch.totalAmount)} · {formatDateTime(batch.createdAt)}</p>
    <p>Successful {batch.successfulPayments} ({formatCurrency(batch.successfulAmount??0)}) · Failed {batch.failedPayments} ({formatCurrency(batch.failedAmount??0)})</p>
    {finance&&batch.status==='DRAFT'&&<Button size="sm" disabled={busy} onClick={()=>run(()=>api.validate(batch.id),'Batch validated')}>Validate batch</Button>}
    {finance&&batch.status==='VALIDATED'&&<Button size="sm" disabled={busy} onClick={()=>{
      if(window.confirm(`Process this simulated batch of ${formatCurrency(batch.totalAmount)}?`)) void run(()=>api.process(batch.id),'Internal processing completed')
    }}>Process simulated batch</Button>}
    {batch.payments.map(job=><div key={job.id} className="border-t py-2"><strong>{job.status}</strong> · {formatCurrency(job.amount)} · Tranche {job.stageId.slice(0,8)} · Attempts {job.attemptCount}
      {job.transactionReference&&<p className="break-all font-mono">{job.transactionReference}</p>}
      {job.gatewayMessage&&<p>{job.gatewayMessage}</p>}
      {finance&&job.status==='FAILED'&&<Button size="sm" disabled={busy} onClick={()=>{
        if(window.confirm('Retry this failed internal payment?')) void run(()=>api.retry(job.id),'Payment retry processed')
      }}>Retry payment</Button>}
    </div>)}
  </article>
}
