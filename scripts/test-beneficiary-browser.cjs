const fs = require('node:fs/promises')
const os = require('node:os')
const path = require('node:path')
const { spawn } = require('node:child_process')
const assert = require('node:assert/strict')
const { setTimeout: delay } = require('node:timers/promises')

async function until(check, description) {
  const deadline = Date.now() + 15000
  while (Date.now() < deadline) {
    const value = await check()
    if (value) return value
    await delay(150)
  }
  throw new Error('Timed out waiting for ' + description)
}

async function main() {
  const [port, email, scheme, adminEmail] = process.argv.slice(2)
  const base = 'http://127.0.0.1:' + port
  const dir = await fs.mkdtemp(path.join(os.tmpdir(), 'sgdts-beneficiary-browser-'))
  const chrome = spawn(process.env.CHROME_BINARY || 'chrome', [
    '--headless=new', '--disable-gpu', '--no-first-run',
    '--remote-debugging-port=0', '--user-data-dir=' + dir, 'about:blank',
  ], { stdio: 'ignore', windowsHide: true })
  let launchError
  chrome.on('error', error => { launchError = error })
  let socket
  try {
    const debugPort = await until(async () => {
      if (launchError) throw launchError
      try { return (await fs.readFile(path.join(dir, 'DevToolsActivePort'), 'utf8')).split('\n')[0] }
      catch (error) { if (error.code !== 'ENOENT') throw error }
    }, 'Chrome debugger')
    const targets = await (await fetch('http://127.0.0.1:' + debugPort + '/json/list')).json()
    socket = new WebSocket(targets.find(target => target.type === 'page').webSocketDebuggerUrl)
    await new Promise((resolve, reject) => {
      socket.addEventListener('open', resolve, { once: true })
      socket.addEventListener('error', reject, { once: true })
    })
    let nextId = 0
    const requests = new Map()
    socket.addEventListener('message', ({ data }) => {
      const message = JSON.parse(data)
      if (!requests.has(message.id)) return
      const { resolve, reject, timeout } = requests.get(message.id)
      clearTimeout(timeout)
      requests.delete(message.id)
      if (message.error) reject(new Error(message.error.message))
      else resolve(message.result)
    })
    const call = (method, params = {}) => new Promise((resolve, reject) => {
      const id = ++nextId
      const timeout = setTimeout(() => {
        requests.delete(id)
        reject(new Error('Chrome did not respond to ' + method))
      }, 10000)
      requests.set(id, { resolve, reject, timeout })
      socket.send(JSON.stringify({ id, method, params }))
    })
    const evaluate = async expression => {
      const data = await call('Runtime.evaluate', { expression, returnByValue: true })
      if (data.exceptionDetails) throw new Error(data.exceptionDetails.exception?.description || 'Browser script failed')
      return data.result.value
    }
    const loaded = text => until(() => evaluate('document.body.innerText.includes(' + JSON.stringify(text) + ')'), text)
    const click = (selector, label) => evaluate(`(() => {
      const el = [...document.querySelectorAll(${JSON.stringify(selector)})].find(element => element.textContent.trim() === ${JSON.stringify(label)} && !element.disabled);
      if (!el) return false;
      el.click();
      return true;
    })()`)
    const fill = async (selector, value) => assert.equal(await evaluate(`(() => {
      const input = document.querySelector(${JSON.stringify(selector)});
      if (!input) return false;
      const prototype = input instanceof HTMLSelectElement ? HTMLSelectElement.prototype : HTMLInputElement.prototype;
      Object.getOwnPropertyDescriptor(prototype, 'value').set.call(input, ${JSON.stringify(value)});
      input.dispatchEvent(new Event(input instanceof HTMLSelectElement ? 'change' : 'input', { bubbles: true }));
      return input.value === ${JSON.stringify(value)};
    })()`), true, selector)

    await call('Page.navigate', { url: base + '/login' })
    await loaded('Sign in to your workspace')
    await until(() => click('a', 'Create a beneficiary account'), 'registration link')
    await loaded('Create a beneficiary account')
    await until(() => evaluate('[...document.querySelectorAll("select[name=state] option")].some(o=>o.value==="Maharashtra")'), 'state directory')
    await fill('input[name=fullName]', 'Browser Beneficiary')
    await fill('input[name=email]', email)
    await fill('input[name=phone]', '+91-9876543210')
    await fill('input[name=address]', '11 Browser Avenue')
    await fill('input[name=dateOfBirth]', '1990-01-01')
    await fill('select[name=state]', 'Maharashtra')
    await until(() => evaluate('[...document.querySelectorAll("select[name=district] option")].some(o=>o.value==="Pune")'), 'cascading district')
    await fill('select[name=district]', 'Pune')
    await fill('input[name=password]', process.env.SGDTS_FIXTURE_PASSWORD)
    await until(() => click('button', 'Create account'), 'create account button')
    await loaded('Account created. You can sign in now.')

    await fill('input[type=email]', email)
    await fill('input[type=password]', process.env.SGDTS_FIXTURE_PASSWORD)
    await until(() => click('button', 'Sign in'), 'sign in button')
    await loaded('Welcome, Browser Beneficiary')
    assert.equal(await evaluate('location.pathname'), '/beneficiary/dashboard')
    await until(() => click('a', 'Browse Subsidy Schemes'), 'scheme navigation link')
    await loaded(scheme)
    await until(() => click('a', 'Beneficiary Profile'), 'profile navigation link')
    await until(() => evaluate('document.querySelector("input[name=address]")?.value === "11 Browser Avenue"'), 'saved profile address')
    await until(() => click('a', 'Notifications'), 'notifications navigation link')
    await loaded('You have no notifications yet.')
    await until(() => evaluate(`(() => {
      const bell = document.querySelector('button[aria-controls="notification-panel"]');
      if (!bell) return false;
      bell.click();
      return true;
    })()`), 'notification bell')
    await loaded('View all notifications')
    await until(() => click('a', 'Help & Grievances'), 'support navigation link')
    await loaded('Open a support ticket')
    await until(() => click('a', 'My Applications'), 'application navigation link')
    await loaded('No applications found')
    await until(() => click('a', 'Browse Subsidy Schemes'), 'return to scheme directory')
    await loaded(scheme)
    await until(() => click('button', 'Apply Now'), 'apply to the active scheme')
    await loaded('Requested amount and applicant details')
    await until(() => click('button', 'Continue to Eligibility Questionnaire'), 'open eligibility questionnaire')
    await until(() => click('button', 'Save draft'), 'save the application draft')
    await until(() => evaluate('new URLSearchParams(location.search).has("draft")'), 'persisted draft reference')
    const savedDraft = await evaluate('location.search')
    await until(() => click('a', 'My Applications'), 'open applications after saving')
    await until(() => click('button', 'Track application'), 'open draft tracking')
    await until(() => click('a', 'Resume draft'), 'resume the saved draft')
    await loaded('Requested amount and applicant details')
    assert.equal(await evaluate('location.search'), savedDraft)
    console.log('Verified browser registration, cascading jurisdiction, sign-in, navigation and draft recovery.')
    if (adminEmail) {
      await call('Page.navigate', { url: base + '/admin/users' })
      await loaded('Access denied')
      await evaluate('localStorage.clear()')
      await call('Page.navigate', { url: base + '/login' })
      await loaded('Sign in to your workspace')
      await fill('input[type=email]', adminEmail)
      await fill('input[type=password]', process.env.SGDTS_FIXTURE_PASSWORD)
      await until(() => click('button', 'Sign in'), 'administrator sign in')
      await loaded('Administration dashboard')
      await loaded('Recent administrative actions')
      await until(() => click('a', 'Operational Monitoring'), 'operational monitoring navigation')
      await loaded('Active workflow tasks')
      await until(() => click('a', 'View escalations'), 'escalation history navigation')
      await loaded('Escalated tasks')
      await until(() => click('a', 'Users and Officers'), 'return to officer directory')
      await loaded('Account directory')
      await until(() => click('button', 'Onboard officer'), 'open onboarding')
      await fill('form input[type=email]', 'officer-' + email)
      await fill('#staff-id', 'BROWSER-E2E')
      await fill('form input[type=password]', process.env.SGDTS_FIXTURE_PASSWORD)
      await fill('#full-name', 'Browser Officer')
      await until(() => evaluate(`[...document.querySelectorAll('form select[id$="-state"] option')].some(o=>o.value==="MH")`), 'admin state directory')
      await fill('form select[id$="-state"]', 'MH')
      await until(() => evaluate(`[...document.querySelectorAll('form select[id$="-district"] option')].some(o=>o.value==="PUN")`), 'admin cascading district')
      await fill('form select[id$="-district"]', 'PUN')
      await fill('#reason-for-change', 'Browser onboarding verification')
      await until(() => click('button', 'Create pending account'), 'submit onboarding')
      await loaded('Officer created and awaiting activation.')
      await loaded('Browser Officer')
      await until(() => click('a', 'Jurisdictions'), 'jurisdiction navigation')
      await loaded('Local jurisdiction register')
      await until(() => evaluate(`[...document.querySelectorAll('form select[id$="-state"] option')].some(o=>o.value==="MH")`), 'locality register state directory')
      await fill('form select[id$="-state"]', 'MH')
      await until(() => evaluate(`[...document.querySelectorAll('form select[id$="-district"] option')].some(o=>o.value==="PUN")`), 'locality register districts')
      await fill('form select[id$="-district"]', 'PUN')
      await fill('#locality-code', 'BROWSER')
      await fill('#locality-name', 'Browser Sub-district')
      await fill('#locality-change-reason', 'Register a browser test sub-district')
      await until(() => click('button', 'Register child locality'), 'register locality')
      await loaded('Locality saved.')
      console.log('Verified administrator onboarding, locality registration and the beneficiary route guard.')

      await call('Page.navigate', { url: base + '/admin/schemes' })
      for (const width of [1280, 768, 390]) {
        await call('Emulation.setDeviceMetricsOverride', { width, height: 800, deviceScaleFactor: 1, mobile: false })
        await until(() => evaluate(`(() => {
          const button = [...document.querySelectorAll('button')].find(element => element.textContent.trim() === 'New Subsidy Scheme')
          if (!button) return false
          button.focus()
          button.click()
          return true
        })()`), 'open scheme editor')
        const activeInDialog = () => evaluate(`document.querySelector('[role="dialog"]').contains(document.activeElement)`)
        await loaded('Configure New Subsidy Scheme')
        assert.equal(await activeInDialog(), true)
        await call('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Tab', windowsVirtualKeyCode: 9 })
        await call('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Tab', windowsVirtualKeyCode: 9 })
        assert.equal(await activeInDialog(), true)
        await call('Input.dispatchKeyEvent', { type: 'keyDown', key: 'Escape', windowsVirtualKeyCode: 27 })
        await call('Input.dispatchKeyEvent', { type: 'keyUp', key: 'Escape', windowsVirtualKeyCode: 27 })
        await until(() => evaluate(`!document.querySelector('[role="dialog"]')`), 'dismiss scheme editor with Escape')
        assert.equal(await evaluate('document.activeElement.textContent.trim()'), 'New Subsidy Scheme')
      }
      console.log('Verified scheme dialog keyboard focus and dismissal at desktop, tablet and mobile widths.')

      await call('Emulation.clearDeviceMetricsOverride')
      await until(() => click('button', 'New Subsidy Scheme'), 'open scheme creation')
      await fill('[role="dialog"] input[name=name]', '   ')
      await until(() => click('[role="dialog"] button', 'Create Scheme'), 'submit invalid scheme to the API')
      await until(() => evaluate(`document.querySelector('[role="dialog"] [role="alert"]')?.textContent.includes('Scheme name is required')`),
        'inline server validation error')
      await until(() => click('[role="dialog"] button', 'Cancel'), 'close scheme creation')

      await until(() => click('button[title="Deactivate Scheme"]', 'Deactivate'), 'open scheme deactivation')
      await until(() => click('[role="dialog"] button', 'Deactivate'), 'confirm scheme deactivation')
      await until(() => evaluate(`Boolean(document.querySelector('button[title="Activate Scheme"]'))`), 'inactive scheme row')
      assert.equal(await evaluate(`document.querySelectorAll('button[title="Edit Scheme Info"], button[title="Configure Eligibility Criteria"], button[title="Configure Verification Routing Rules"]').length`), 0)
      console.log('Verified inline backend validation and draft-only controls on an inactive scheme.')
    }
  } finally {
    if (socket) socket.close()
    chrome.kill()
    await fs.rm(dir, { recursive: true, force: true, maxRetries: 6, retryDelay: 150 })
  }
}
main().catch(error => { console.error(error.message); process.exitCode = 1 })

