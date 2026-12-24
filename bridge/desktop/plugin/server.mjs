import { once } from 'node:events'
import { loadRoute, pingRoute } from './route.mjs'

const noncePattern = /^[A-Za-z0-9_-]{1,128}$/
const serverInfo = { name: 'breed-ping', version: '0.1.0' }
const tool = {
  name: 'breed_ping',
  description: 'Check the local desktop process or one configured bridge. Never falls back to local.',
  inputSchema: {
    type: 'object', additionalProperties: false, required: ['via', 'nonce'],
    properties: {
      via: { type: 'string', enum: ['desktop', 'bridge'] },
      nonce: { type: 'string', pattern: noncePattern.source, maxLength: 128 }
    }
  },
  annotations: { readOnlyHint: true, destructiveHint: false, openWorldHint: true }
}

function valid(input) {
  return input && Object.keys(input).length === 2 &&
    (input.via === 'desktop' || input.via === 'bridge') &&
    typeof input.nonce === 'string' && noncePattern.test(input.nonce)
}

const output = (id, result) => ({ jsonrpc: '2.0', id, result })
const error = (id, code, message) => ({ jsonrpc: '2.0', id, error: { code, message } })
const failed = (id, text) => output(id, { isError: true, content: [{ type: 'text', text }] })

function success(id, input, observedAt) {
  const value = { status: 'ok', via: input.via, nonce: input.nonce, observedAt }
  return output(id, { content: [{ type: 'text', text: JSON.stringify(value) }], structuredContent: value })
}

function session(route, publish) {
  let phase = 'new'
  let active
  function cancel() {
    active?.controller.abort()
    active = undefined
  }

  function dispatch(request) {
    if (!request || request.jsonrpc !== '2.0' || typeof request.method !== 'string')
      return error(null, -32600, 'Invalid request')
    const { method, params, id } = request
    if (id === undefined) {
      if (method === 'notifications/initialized' && phase === 'starting') phase = 'ready'
      if (method === 'notifications/cancelled' && active && params?.requestId === active.id) cancel()
      return
    }
    if (!Number.isSafeInteger(id) && typeof id !== 'string') return error(null, -32600, 'Invalid ID')
    if (method === 'ping') return output(id, {})
    if (method === 'initialize' && phase === 'new') {
      if (typeof params?.protocolVersion !== 'string') return error(id, -32602, 'Missing protocol version')
      phase = 'starting'
      const versions = ['2025-11-25', '2025-06-18', '2025-03-26']
      const protocolVersion = versions.includes(params.protocolVersion) ? params.protocolVersion : versions[0]
      return output(id, { protocolVersion, capabilities: { tools: {} }, serverInfo })
    }
    if (phase !== 'ready') return error(id, -32600, 'Initialize first')
    if (method === 'tools/list') return output(id, { tools: [tool] })
    if (method !== 'tools/call') return error(id, -32601, 'Unknown method')
    const input = params?.arguments
    if (params?.name !== tool.name || !valid(input)) return error(id, -32602, 'Invalid ping')
    if (input.via === 'desktop') return success(id, input, new Date().toISOString())
    if (!route) return failed(id, 'BRIDGE_DISABLED')
    if (active) return failed(id, 'BRIDGE_BUSY')

    const call = { id, controller: new AbortController() }
    active = call
    pingRoute(route, call.controller.signal).then(
      time => success(id, input, time), () => failed(id, 'BRIDGE_UNAVAILABLE')
    ).then(message => {
      if (active !== call) return
      active = undefined
      publish(message)
    })
  }
  return { dispatch, cancel }
}

// Bound a whole JSON-RPC message before parsing. Drop an oversized line through its LF.
async function serve(route) {
  const send = message => process.stdout.write(JSON.stringify(message) + '\n')
  const { dispatch, cancel } = session(route, send)
  const buffer = Buffer.alloc(16384)
  const decoder = new TextDecoder('utf-8', { fatal: true })
  let size = 0
  try {
    for await (const chunk of process.stdin) {
      for (const byte of chunk) {
        if (byte !== 10) {
          if (size < buffer.length) buffer[size] = byte
          if (size <= buffer.length) size++
          continue
        }
        let request, response
        if (size > buffer.length) {
          response = error(null, -32600, 'Message too large')
        } else {
          try {
            request = JSON.parse(decoder.decode(buffer.subarray(0, size)))
          } catch {
            response = error(null, -32700, 'Invalid JSON')
          }
        }
        size = 0
        response ??= dispatch(request)
        if (response && !send(response)) await once(process.stdout, 'drain')
      }
    }
  } finally {
    cancel()
  }
}

try {
  await serve(loadRoute(process.env))
} catch {
  process.stderr.write('Breed ping unavailable. Check startup settings.\n')
  process.exitCode = 1
}
