// Test harness only. Launch exactly the command declared by the portable package.
import { readFileSync } from 'node:fs'
import { spawn } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { createInterface } from 'node:readline'
import { once } from 'node:events'
import assert from 'node:assert/strict'

const root = fileURLToPath(new URL('./plugin/', import.meta.url))
const read = file => JSON.parse(readFileSync(root + file, 'utf8'))
const config = read('mcp.json').mcpServers['breed-ping']
const id = read('plugin.json')
const expand = value => value.replace('${PLUGIN_ROOT}', root)
assert.equal(config.type, 'stdio')
assert.equal(config.command, 'node')
assert.equal(id.name, 'breed-ping')

export const call = (via, nonce = 'same-probe') => ({
  method: 'tools/call', params: { name: 'breed_ping', arguments: { via, nonce } }
})

export function start(env = {}) {
  const child = spawn(process.execPath, config.args.map(expand), {
    cwd: expand(config.cwd), env, timeout: 20000
  })
  const closed = once(child, 'close')
  const lines = createInterface({ input: child.stdout })[Symbol.asyncIterator]()
  let errors = '', sequence = 0
  child.stderr.setEncoding('utf8').on('data', chunk => { errors += chunk })
  const write = data => child.stdin.write(data + '\n')
  const send = request => write(JSON.stringify({ jsonrpc: '2.0', ...request }))
  async function next() {
    const { done, value } = await lines.next()
    assert.equal(done, false, 'Unexpected end of MCP stream')
    return JSON.parse(value)
  }
  async function ask(request) {
    const id = ++sequence
    send({ ...request, id })
    const reply = await next()
    assert.equal(reply.id, id)
    return reply
  }
  async function initialize() {
    const { result } = await ask({ method: 'initialize', params: {
      protocolVersion: '2025-11-25', capabilities: {}, clientInfo: { name: 'fixture', version: '1' }
    } })
    assert.deepEqual(result.serverInfo, { name: id.name, version: id.version })
    send({ method: 'notifications/initialized' })
  }
  async function close(expected = 0) {
    child.stdin.end()
    const [code] = await closed
    assert.equal(code, expected)
    if (expected === 0) assert.equal(errors, '')
    return errors
  }
  return { write, next, send, ask, initialize, close }
}
