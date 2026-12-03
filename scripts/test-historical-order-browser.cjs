// Launched by HistoricalOrderBrowserTest against an isolated Spring Boot server.
const {chromium}=require(process.env.PLAYWRIGHT_MODULE || 'playwright')
const assert=require('node:assert/strict')
const [port,run,orderDate,applicationId]=process.argv.slice(2)
const base='http://127.0.0.1:'+port
async function main(){
  const browser=await chromium.launch({headless:true,executablePath:process.env.CHROME_BINARY || undefined})
  try{
    async function login(role){
      const page=await browser.newPage()
      page.setDefaultTimeout(12000)
      page.on('pageerror',error=>console.error('Browser error:',error.message))
      page.on('response',response=>{if(response.status()>=400)console.log(response.status(),new URL(response.url()).pathname)})
      await page.goto(base+'/login')
      const adminWorkspace=['ADMINISTRATOR','AUDITOR'].includes(role)
      await page.getByRole('radio',{name:adminWorkspace?'Administrator':'Officer',exact:true}).check()
      if (!adminWorkspace) await page.getByLabel('Officer type').selectOption(role)
      await page.getByLabel('Email').fill(role.toLowerCase()+'-'+run+'@example.test')
      await page.getByLabel('Password').fill(process.env.SGDTS_FIXTURE_PASSWORD)
      await page.getByRole('button',{name:'Sign in',exact:true}).click()
      await page.waitForURL(role==='AUDITOR'?'**/admin/reports':'**/dashboard')
      return page
    }
    const admin=await login('ADMINISTRATOR')
    async function verifyPages(page,paths){
      for(const path of paths){
        const errors=[]
        const inspect=response=>{
          if(response.url().includes('/api/') && response.status()>=400) errors.push(response.status()+' '+new URL(response.url()).pathname)
        }
        page.on('response',inspect)
        try{
          await page.goto(base+path)
          await page.waitForLoadState('networkidle')
          assert.equal(new URL(page.url()).pathname,path)
          assert.deepEqual(errors,[],path)
        } finally {page.off('response',inspect)}
      }
    }
    for(const role of ['FIELD_OFFICER','FIELD_VERIFICATION_OFFICER','DISTRICT_OFFICER']){
      const page=await login(role)
      const queue=page.waitForResponse(r=>new URL(r.url()).pathname==='/api/v1/officer/workspace/tasks')
      await page.goto(base+'/officer/tasks')
      assert.equal((await queue).status(),200,role+' task queue')
      await page.getByRole('heading',{name:'Verification Task Queue'}).waitFor()
      await verifyPages(page,['/officer/history','/officer/compliance',...(role==='DISTRICT_OFFICER'?['/officer/reports']:[])])
      await page.close()
    }
    const auditor=await login('AUDITOR')
    await verifyPages(auditor,['/admin/reports','/admin/compliance','/admin/audit'])
    await auditor.goto(base+'/admin/users')
    await auditor.getByText('Access denied',{exact:true}).waitFor()
    await auditor.close()
    await admin.goto(base+'/admin/compliance')
    await admin.getByRole('button',{name:'Scheme rules'}).click()
    await admin.waitForLoadState('networkidle')
    await admin.getByLabel('Rule key').fill('PUMP_RECEIPT')
    await admin.getByLabel('Title',{exact:true}).fill('Water pump receipt DEMO-101')
    await admin.getByRole('button',{name:'Publish new rule version'}).click()
    await admin.getByText(/New rule version published successfully/).waitFor()
    await admin.reload()
    await admin.getByRole('button',{name:'Scheme rules'}).click()
    await admin.locator('input[value="PUMP_RECEIPT"]').waitFor()
    await admin.goto(base+'/admin/verification')
    await admin.getByPlaceholder('Application UUID...').fill(applicationId)
    await admin.getByRole('button',{name:'Inspect',exact:true}).click()
    await admin.getByLabel('State or territory',{exact:true}).selectOption('HB')
    const panel=admin.getByRole('heading',{name:'Historical sanction orders'}).locator('..')
    const fixture=panel.getByText('BROWSER-'+run,{exact:false}).locator('..')
    await fixture.getByRole('button',{name:'Refer for review'}).click()
    await panel.getByLabel('Sanctioning officer').selectOption('SANCTIONING_OFFICER-'+run)
    await panel.getByLabel('Referral reason').fill('Reconcile the original source order')
    await panel.getByRole('button',{name:'Assign historical review'}).click()
    await panel.getByRole('button',{name:'Inspect assignments'}).waitFor()
    const sanction=await login('SANCTIONING_OFFICER')
    await sanction.goto(base+'/officer/tasks')
    await sanction.getByRole('row').filter({hasText:'BROWSER-'+run}).getByRole('button',{name:'Open workspace'}).click()
    await sanction.getByLabel('Original order reference').fill('ARCHIVE-'+run)
    await sanction.getByLabel('Original issuing authority').fill('Original issuing authority')
    await sanction.getByLabel('Original order date').fill(orderDate)
    await sanction.getByLabel('Sanction amount').fill('36001')
    await sanction.getByLabel('Reasons and required next action').fill('Confirmed against the original sanction register')
    await sanction.getByRole('button',{name:'Record original order'}).click()
    await sanction.getByRole('alert').filter({hasText:'does not match'}).waitFor()
    await sanction.getByLabel('Sanction amount').fill('36000.50')
    await sanction.getByRole('button',{name:'Record original order'}).click()
    await sanction.getByText('Sanction order · ARCHIVE-'+run).waitFor()
    await admin.reload()
    await admin.getByRole('button',{name:'Inspect assignments'}).click()
    await admin.getByLabel('State or territory',{exact:true}).selectOption('HB')
    const row=admin.getByRole('row').filter({hasText:'FINANCE REVIEW'})
    await row.getByRole('combobox').selectOption('FINANCE_OFFICER-'+run)
    await row.getByPlaceholder('Required reason (at least 8 characters)').fill('Independent finance review of source order')
    await row.getByRole('button',{name:'Assign work'}).click()
    await row.getByRole('button',{name:'Reassign'}).waitFor()
    const finance=await login('FINANCE_OFFICER')
    await verifyPages(finance,['/officer/disbursements','/officer/reports'])
    await finance.goto(base+'/officer/tasks')
    await finance.getByRole('row').filter({hasText:'BROWSER-'+run}).getByRole('button',{name:'Open workspace'}).click()
    await finance.getByRole('button',{name:'Validate sanction order'}).click()
    await finance.getByText('Historical order reconciled with the existing plan.').waitFor()
    await finance.reload()
    await finance.getByText(/EXISTING PLAN RECONCILED/).waitFor()
    const popupPromise=finance.waitForEvent('popup')
    await finance.getByRole('button',{name:'Print / save PDF'}).click()
    const popup=await popupPromise
    await popup.getByText('Sanction order · ARCHIVE-'+run).waitFor()
    assert.equal(await popup.getByRole('navigation').count(),0)
    // Chrome's native print dialog owns the popup. Render its exact document in
    // a separate tab to verify PDF output without issuing two print jobs on one tab.
    const exportPage=await browser.newPage()
    await exportPage.setContent(await popup.content())
    const pdf=await exportPage.pdf({format:'A4'})
    assert.equal(pdf.subarray(0,5).toString(),'%PDF-')
    console.log('Browser verified referral, mismatch rejection, original order, independent assignment, validation, reload and isolated order PDF.')
  } finally {await browser.close()}
}
main().catch(error=>{console.error(error.message);process.exitCode=1})
