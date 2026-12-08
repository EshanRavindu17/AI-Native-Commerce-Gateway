import { origin, session } from '../../../lib/session'
export async function POST(req: Request, ctx: {params:Promise<{operation:string}>}) {
  const operation = (await ctx.params).operation
  if (!['discovery','search'].includes(operation)) return new Response(null,{status:404})
  if (req.headers.get('origin') !== origin()) return new Response(null,{status:403})
  const identity = await session()
  if (!identity) return new Response(null,{status:401})
  if (!req.headers.get('content-type')?.startsWith('application/json')) return new Response(null,{status:415})
  const reader = req.body?.getReader()
  if (!reader) return new Response(null,{status:400})
  const chunks: Uint8Array[] = []
  let length = 0
  for (;;) {
    const {done,value} = await reader.read()
    if (done) break
    length += value.length
    if (length > 16384) { await reader.cancel(); return new Response(null,{status:413}) }
    chunks.push(value)
  }
  try {
    const path = operation === 'search' ? '/v1/products/search' : '/v1/discovery'
    const upstream = await fetch(new URL(path, process.env.COMMERCE_URL!), {
      method: 'POST', redirect:'error', headers: {Authorization: 'Bearer ' + identity.token,'Content-Type':'application/json'},
      body: Buffer.concat(chunks).toString('utf8'), cache:'no-store', signal: AbortSignal.timeout(40000) })
    return new Response(upstream.body,{status:upstream.status,headers:{
      'Content-Type':upstream.headers.get('content-type') ?? 'application/json','Cache-Control':'no-store',
      'X-Trace-Id':upstream.headers.get('x-trace-id') ?? ''}})
  } catch { return new Response(null,{status:503}) }
}
