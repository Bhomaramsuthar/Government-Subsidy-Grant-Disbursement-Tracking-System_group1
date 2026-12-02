import { performance } from 'node:perf_hooks'

const origin = new URL(process.env.SGDTS_MEASURE_ORIGIN || 'http://127.0.0.1:8080')
const token = process.env.SGDTS_MEASURE_TOKEN
const paths = process.argv.slice(2)
if (paths.length === 0 || paths.some(path => !path.startsWith('/api/v1/') && !path.startsWith('/actuator/health'))) {
  throw new Error('Provide API or health GET paths for the role being measured')
}

const headers = token ? { Authorization: 'Bearer ' + token } : {}
for (const path of paths) {
  const url = new URL(path, origin)
  if (url.origin !== origin.origin || (!url.pathname.startsWith('/api/v1/') && !url.pathname.startsWith('/actuator/health'))) {
    throw new Error('Measurement paths must stay under the configured API origin')
  }
  const times = []
  const statuses = {}
  for (let run = 0; run < 11; run += 1) {
    const start = performance.now()
    const response = await fetch(url, { headers, redirect: 'error', signal: AbortSignal.timeout(15_000) })
    const body = response.body?.getReader()
    if (body) {
      while (!(await body.read()).done) { /* Include transfer time without retaining the response. */ }
    }
    if (run > 0) {
      statuses[response.status] = (statuses[response.status] || 0) + 1
      times.push(performance.now() - start)
    }
    if (!response.ok) process.exitCode = 1
  }
  times.sort((a, b) => a - b)
  console.log(JSON.stringify({
    endpoint: url.pathname,
    statuses,
    medianMs: Number(((times[4] + times[5]) / 2).toFixed(2)),
    p95Ms: Number(times[Math.ceil(times.length * 0.95) - 1].toFixed(2)),
  }))
}
