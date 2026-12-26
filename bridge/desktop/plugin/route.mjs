import { randomBytes, X509Certificate } from 'node:crypto'
import { readFileSync } from 'node:fs'
import { isIP } from 'node:net'
import { isAbsolute } from 'node:path'
import { connect, createSecureContext } from 'node:tls'

const fields = ['HOST', 'PORT', 'TARGET', 'CA', 'GATEWAY_CERT', 'CALLER_CERT', 'CALLER_KEY']

// Only process startup can choose the destination and read credential files.
export function loadRoute(env) {
  const values = fields.map(key => env['BREED_PING_' + key])
  if (values.every(value => value === undefined)) return null
  const [host, port, target, ...paths] = values
  if (values.some(value => !value) || !paths.every(isAbsolute) ||
      !/^[a-z][a-z0-9-]{0,62}$/.test(target) ||
      !/^[1-9][0-9]{0,4}$/.test(port) || Number(port) > 65535 ||
      !(isIP(host) || (host.length <= 253 && host.split('.').every(part =>
        /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/i.test(part))))) {
    throw new Error('Invalid route')
  }
  const [ca, gateway, cert, key] = paths.map(path => readFileSync(path))
  const pin = new X509Certificate(gateway)
  const caller = new X509Certificate(cert)
  if (pin.publicKey.equals(caller.publicKey)) throw new Error('Roles share a key')
  const secureContext = createSecureContext({ ca, cert, key, minVersion: 'TLSv1.3' })
  return Object.freeze({ host, port: Number(port), target, pin, caller, secureContext })
}

// A fresh wire correlation never forwards the MCP argument to the remote host.
export function parsePong(line, target, correlation, sent, received) {
  const [verb, client, nonce, observedAt, ...extra] = line.split(' ')
  if (verb !== 'PONG/1' || client !== target || nonce !== correlation || extra.length ||
      !/^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?Z$/.test(observedAt)) return null
  const time = Date.parse(observedAt)
  if (!Number.isFinite(time) || time < sent || time > received ||
      new Date(time).toISOString().slice(0, 19) !== observedAt.slice(0, 19)) return null
  return observedAt
}

export function pingRoute(route, signal) {
  const { host, port, target, pin, caller, secureContext } = route
  const correlation = randomBytes(24).toString('base64url')
  return new Promise((resolve, reject) => {
    const socket = connect({
      host, port, secureContext, rejectUnauthorized: true,
      servername: isIP(host) ? undefined : host, signal
    })
    let sent, line = '', finished = false
    const timer = setTimeout(() => finish(null), 8000)
    function finish(value) {
      if (finished) return
      finished = true
      clearTimeout(timer)
      socket.destroy()
      if (value) resolve(value)
      else reject(new Error('Bridge unavailable'))
    }
    socket.once('secureConnect', () => {
      const now = Date.now()
      if (!socket.authorized || socket.getProtocol() !== 'TLSv1.3' ||
          !socket.getPeerCertificate().raw?.equals(pin.raw) ||
          !socket.getCertificate()?.raw?.equals(caller.raw) ||
          [pin, caller].some(cert => now < Date.parse(cert.validFrom) || now > Date.parse(cert.validTo))) {
        return finish(null)
      }
      sent = now
      socket.write('PING/1 ' + target + ' ' + correlation + '\n')
    })
    socket.on('data', chunk => {
      if (sent === undefined) return finish(null)
      for (const byte of chunk) {
        if (byte === 10) return finish(parsePong(line, target, correlation, sent, Date.now()))
        if (byte < 32 || byte > 126 || line.length >= 320) return finish(null)
        line += String.fromCharCode(byte)
      }
    })
    socket.on('error', () => finish(null))
    socket.once('close', () => finish(null))
  })
}
