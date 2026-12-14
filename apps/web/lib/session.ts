import 'server-only'
import { randomBytes } from 'node:crypto'
import { cookies } from 'next/headers'
import * as oidc from 'openid-client'

type Login = { kind: 'login', state: string, nonce: string, verifier: string }
type Session = { kind: 'session', token: string }
type Entry = (Login | Session) & { expires: number }
const runtime = globalThis as typeof globalThis & { commerceSessions?: Map<string, Entry> }
const entries = runtime.commerceSessions ??= new Map<string, Entry>()
const cookie = 'commerce_session'

export function origin() {
  const url = new URL(process.env.WEB_ORIGIN!)
  if (url.protocol !== 'https:' && !['localhost','127.0.0.1'].includes(url.hostname)) throw Error('HTTPS required')
  return url.origin
}
async function configuration() {
  const issuer = new URL(process.env.CATALOG_ISSUER!)
  const local = issuer.protocol === 'http:' && ['localhost','127.0.0.1'].includes(issuer.hostname)
  return oidc.discovery(issuer, process.env.OIDC_CLIENT_ID!, process.env.OIDC_CLIENT_SECRET!,
    undefined, { execute: local ? [oidc.allowInsecureRequests,oidc.enableNonRepudiationChecks] : [oidc.enableNonRepudiationChecks] })
}
async function save(value: Entry) {
  const jar = await cookies()
  const old = jar.get(cookie)?.value
  if (old) entries.delete(old)
  for (const [key, item] of entries) if (item.expires <= Date.now()) entries.delete(key)
  if (entries.size >= 4096) throw Error('Session capacity exceeded')
  const id = randomBytes(32).toString('hex')
  entries.set(id, value)
  jar.set(cookie, id, { httpOnly: true, sameSite: 'lax', secure: origin().startsWith('https:'),
    path: '/', expires: new Date(value.expires) })
}
async function current() {
  const id = (await cookies()).get(cookie)?.value
  const value = id && entries.get(id)
  return value && value.expires > Date.now() ? value : undefined
}
export async function session() {
  const entry = await current()
  return entry?.kind === 'session' ? entry : undefined
}
export async function logout() {
  const jar = await cookies()
  entries.delete(jar.get(cookie)?.value ?? '')
  jar.delete(cookie)
}
export async function login() {
  const config = await configuration()
  const verifier = oidc.randomPKCECodeVerifier()
  const nonce = oidc.randomNonce()
  const state = oidc.randomState()
  const url = oidc.buildAuthorizationUrl(config, { response_type: 'code', scope: 'openid catalog.read cart.write',
    redirect_uri: origin() + '/auth/callback', code_challenge_method: 'S256',
    code_challenge: await oidc.calculatePKCECodeChallenge(verifier), state, nonce })
  await save({ kind: 'login', state, nonce, verifier, expires: Date.now() + 300000 })
  return url
}
export async function callback(request: Request) {
  const pending = await current()
  await logout()
  if (pending?.kind !== 'login') throw Error('Login expired')
  const url = new URL('/auth/callback', origin())
  url.search = new URL(request.url).search
  const tokens = await oidc.authorizationCodeGrant(await configuration(), url, {
    pkceCodeVerifier: pending.verifier, expectedNonce: pending.nonce, expectedState: pending.state, idTokenExpected: true })
  const lifetime = Math.min(tokens.expires_in ?? 300, 3600)
  await save({ kind: 'session', token: tokens.access_token, expires: Date.now() + lifetime * 1000 })
}
