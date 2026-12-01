import { spawn } from 'node:child_process'
import { watch } from 'node:fs'
import { resolve } from 'node:path'

const root = resolve(import.meta.dirname, '..')
const frontend = resolve(root, 'frontend')
const isWindows = process.platform === 'win32'
function run(command, args, cwd) {
  const child = spawn(command, args, { cwd, stdio: 'inherit', shell: isWindows })
  child.on('error', error => console.error(`[dev-stack] Could not start ${command}:`, error.message))
  return child
}

const backend = run(isWindows ? 'mvnw.cmd' : './mvnw', ['spring-boot:run'], root)
const vite = run(isWindows ? 'npm.cmd' : 'npm', ['run', 'dev', '--', '--host', '127.0.0.1'], frontend)

let compileTimer
let compiling = false
let compileAgain = false
function scheduleCompile(changedPath) {
  if (!changedPath || !/\.(java|properties|yml|yaml|sql)$/i.test(changedPath)) return
  clearTimeout(compileTimer)
  compileTimer = setTimeout(async () => {
    if (compiling) { compileAgain = true; return }
    compiling = true
    do {
      compileAgain = false
      console.log(`[dev-stack] Backend source changed (${changedPath}); compiling for DevTools restart…`)
      const command = isWindows ? 'mvnw.cmd' : './mvnw'
      const compile = spawn(command, ['-q', '-DskipTests', 'compile'], { cwd: root, stdio: 'inherit', shell: isWindows })
      await new Promise(resolveExit => compile.on('exit', code => {
        if (code !== 0) console.error(`[dev-stack] Compile failed (exit ${code}); fix the reported error and save again.`)
        else console.log('[dev-stack] Compile complete; Spring DevTools will restart the backend.')
        resolveExit()
      }))
    } while (compileAgain)
    compiling = false
  }, 800)
}

const watchers = []
for (const dir of [resolve(root, 'src/main/java'), resolve(root, 'src/main/resources')]) {
  try {
    watchers.push(watch(dir, { recursive: true }, (_event, filename) => scheduleCompile(filename?.toString())))
  } catch (error) {
    console.error(`[dev-stack] Could not watch ${dir}:`, error.message)
  }
}

console.log('[dev-stack] Frontend: http://localhost:5173')
console.log('[dev-stack] Backend:  http://localhost:8080')
console.log('[dev-stack] Frontend changes use Vite HMR; backend source changes compile and trigger Spring DevTools restart.')
console.log('[dev-stack] Leave this terminal open. Press Ctrl+C to stop both services.')

function stop() {
  for (const watcher of watchers) watcher.close()
  clearTimeout(compileTimer)
  backend.kill()
  vite.kill()
  process.exit(0)
}
process.on('SIGINT', stop)
process.on('SIGTERM', stop)
