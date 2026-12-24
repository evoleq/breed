import assert from 'node:assert/strict'
import { call, start } from './session.mjs'

const mcp = start(process.env)
try {
  await mcp.initialize()
  for (const via of ['desktop', 'bridge']) {
    const { result } = await mcp.ask(call(via))
    assert.equal(result.structuredContent?.via, via)
    assert.equal(result.structuredContent.status, 'ok')
    assert.equal(result.structuredContent.nonce, 'same-probe')
    assert.ok(Number.isFinite(Date.parse(result.structuredContent.observedAt)))
  }
} finally { await mcp.close() }
