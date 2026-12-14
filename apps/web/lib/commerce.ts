import { origin, session } from './session'
export async function forward(req: Request, path: string) {
  if (req.headers.get('origin') !== origin()) return new Response(null,{status:403})
  const identity = await session()
  if (!identity) return new Response(null,{status:401})
  if (req.body && !req.headers.get('content-type')?.startsWith('application/json')) return new Response(null,{status:415})
  const reader = req.body?.getReader()
  const chunks: Uint8Array[] = []
  let length = 0
  while (reader) {
    const {done,value} = await reader.read()
    if (done) break
    length += value.length
    if (length > 16384) { await reader.cancel(); return new Response(null,{status:413}) }
    chunks.push(value)
  }
  try {
    const headers = new Headers({Authorization: 'Bearer ' + identity.token,'Content-Type':'application/json'})
    const version = req.headers.get('if-match')
    if(version) headers.set('If-Match',version)
    const upstream = await fetch(new URL(path, process.env.COMMERCE_URL!), {
      method: req.method, redirect:'error', headers,
      body: length ? Buffer.concat(chunks).toString('utf8') : undefined, cache:'no-store', signal: AbortSignal.timeout(40000) })
    return new Response(upstream.body,{status:upstream.status,headers:{
      'Content-Type':upstream.headers.get('content-type') ?? 'application/json','Cache-Control':'no-store',
      'X-Trace-Id':upstream.headers.get('x-trace-id') ?? ''}})
  } catch { return new Response(null,{status:503}) }
}
