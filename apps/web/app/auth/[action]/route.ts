import { callback, login, logout, origin } from '../../../lib/session'
type Context = { params: Promise<{action:string}> }
export async function GET(req: Request, ctx: Context) {
  const {action} = await ctx.params
  try {
    if (action === 'login') return Response.redirect(await login(), 303)
    if (action === 'callback') {
      await callback(req)
      return Response.redirect(origin(),303)
    }
    return new Response(null,{status:404})
  } catch { return new Response('Sign-in could not be completed. Please return to the catalog and try again.',{status:503}) }
}
export async function POST(req: Request, ctx: Context) {
  if ((await ctx.params).action !== 'logout') return new Response(null,{status:404})
  if (req.headers.get('origin') !== origin()) return new Response(null,{status:403})
  await logout()
  return Response.redirect(origin(),303)
}
