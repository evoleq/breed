import assert from 'node:assert/strict'
import { test } from 'node:test'
import { call, start } from './session.mjs'
import { parsePong } from './plugin/route.mjs'

test('one tool, explicit destination and no remote fallback', async () => {
  const mcp = start()
  try {
    assert.equal((await mcp.ask(call('desktop'))).error.code, -32600)
    await mcp.initialize()
    const list = await mcp.ask({ method: 'tools/list' })
    assert.deepEqual(list.result.tools.map(tool => tool.name), ['breed_ping'])
    const local = (await mcp.ask(call('desktop'))).result.structuredContent
    assert.equal(local.via, 'desktop')
    assert.equal(local.status, 'ok')
    assert.equal(local.nonce, 'same-probe')
    assert.ok(Number.isFinite(Date.parse(local.observedAt)))
    const remote = (await mcp.ask(call('bridge'))).result
    assert.equal(remote.isError, true)
    assert.equal(remote.content[0].text, 'BRIDGE_DISABLED')
  } finally { await mcp.close() }
})

test('tool input cannot select hosts, change actions or inject a frame', async () => {
  const mcp = start()
  try {
    await mcp.initialize()
    const override = call('bridge')
    override.params.arguments.host = 'untrusted.invalid'
    const wrong = call('desktop')
    wrong.params.name = 'configure'
    for (const request of [override, wrong, call('other'), call('desktop', ''),
      call('bridge', 'a\nb'), call('desktop', 'a'.repeat(129))]) {
      assert.equal((await mcp.ask(request)).error.code, -32602)
    }
    assert.equal((await mcp.ask({ method: 'resources/list' })).error.code, -32601)
  } finally { await mcp.close() }
})

test('oversized and invalid messages are discarded, then a new valid call succeeds', async () => {
  const mcp = start()
  try {
    await mcp.initialize()
    mcp.write('x'.repeat(18000))
    assert.equal((await mcp.next()).error.code, -32600)
    mcp.write('{')
    assert.equal((await mcp.next()).error.code, -32700)
    assert.equal((await mcp.ask(call('desktop'))).result.structuredContent.status, 'ok')
  } finally { await mcp.close() }
})

test('incomplete credentials fail at startup without disclosing paths', async () => {
  const bad = start({ BREED_PING_CALLER_KEY: '/private-fixture' })
  const output = await bad.close(1)
  assert.equal(output, 'Breed ping unavailable. Check startup settings.\n')
})

test('wire response must match target, fresh correlation and observation window', () => {
  const stamp = '2026-01-01T10:00:00.123456789Z'
  const now = Date.parse(stamp)
  const frame = 'PONG/1 test-client fresh ' + stamp
  const verify = line => parsePong(line, 'test-client', 'fresh', now, now + 5)
  assert.equal(verify(frame), stamp)
  for (const line of [frame.replace('fresh','old'), frame.replace('test-client','other'),
    frame.replace('PONG','PING'), frame.replace('.123', '.122'), frame.replace('.123','.129'),
    frame + ' extra', frame.replace('01-01','02-31')]) assert.equal(verify(line), null)
})
