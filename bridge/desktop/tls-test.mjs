import { test } from 'node:test'
import assert from 'node:assert/strict'
import { once } from 'node:events'
import { execFileSync } from 'node:child_process'
import { mkdtempSync, readFileSync, rmSync } from 'node:fs'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { createServer } from 'node:tls'
import { call, start } from './session.mjs'

function certificate(dir, name) {
  const key = join(dir, name + '.key')
  const cert = join(dir, name + '.pem')
  execFileSync('openssl', ['req', '-x509', '-newkey', 'ec', '-pkeyopt', 'ec_paramgen_curve:prime256v1',
    '-nodes', '-days', '1', '-subj', '/CN=' + name, '-addext', 'subjectAltName=IP:127.0.0.1',
    '-keyout', key, '-out', cert], { stdio: 'ignore' })
  return { key, cert }
}

test('mTLS caller checks the server pin, correlates responses and discards cancelled calls', async t => {
  const dir = mkdtempSync(join(tmpdir(), 'ping-'))
  t.after(() => rmSync(dir, { recursive: true, force: true }))
  const caller = certificate(dir, 'caller')
  const gate = certificate(dir, 'gateway')
  const other = certificate(dir, 'other')
  const server = createServer({
    cert: readFileSync(gate.cert), key: readFileSync(gate.key), ca: readFileSync(caller.cert),
    minVersion: 'TLSv1.3', requestCert: true, rejectUnauthorized: true
  })
  const seen = []
  let behavior = 'reply'
  server.on('secureConnection', socket => {
    socket.on('error', () => socket.destroy())
    let line = ''
    socket.on('data', chunk => {
      line += chunk.toString('ascii')
      if (!line.includes('\n')) return
      const [, nonce] = /^PING\/1 test-client ([A-Za-z0-9_-]+)\n$/.exec(line)
      seen.push(nonce)
      if (behavior === 'stall') return
      const echoed = behavior === 'replay' ? seen[0] : nonce
      socket.end('PONG/1 test-client ' + echoed + ' ' + new Date().toISOString() + '\n')
    })
  })
  server.listen(0, '127.0.0.1')
  await once(server, 'listening')
  t.after(() => server.close())
  const env = {
    BREED_PING_HOST: '127.0.0.1', BREED_PING_PORT: String(server.address().port),
    BREED_PING_TARGET: 'test-client', BREED_PING_CA: gate.cert,
    BREED_PING_GATEWAY_CERT: gate.cert, BREED_PING_CALLER_CERT: caller.cert, BREED_PING_CALLER_KEY: caller.key
  }
  const rejected = start({ ...env, BREED_PING_GATEWAY_CERT: other.cert })
  try {
    await rejected.initialize()
    assert.equal((await rejected.ask(call('bridge'))).result.isError, true)
    assert.equal(seen.length, 0)
  } finally { await rejected.close() }

  const mcp = start(env)
  try {
    await mcp.initialize()
    const reply = (await mcp.ask(call('bridge'))).result.structuredContent
    assert.equal(reply.via, 'bridge')
    assert.equal(reply.nonce, 'same-probe')
    assert.notEqual(seen[0], reply.nonce)
    behavior = 'replay'
    assert.equal((await mcp.ask(call('bridge'))).result.isError, true)
    assert.notEqual(seen[0], seen[1])
    behavior = 'stall'
    mcp.send({ id: 101, ...call('bridge') })
    assert.equal((await mcp.ask(call('bridge'))).result.content[0].text, 'BRIDGE_BUSY')
    mcp.send({ method: 'notifications/cancelled', params: { requestId: 101 } })
    behavior = 'reply'
    assert.equal((await mcp.ask(call('bridge'))).result.structuredContent.status, 'ok')
  } finally { await mcp.close() }
})
