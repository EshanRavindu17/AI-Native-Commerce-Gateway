import {forward} from '../../../../../../lib/commerce'
type Context = {params:Promise<{id:string;variant:string}>}
const uuid=/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i
async function change(req:Request,ctx:Context) {
  const {id,variant}=await ctx.params
  if(!uuid.test(id)||!uuid.test(variant)) return new Response(null,{status:404})
  return forward(req,`/v1/carts/${id}/items/${variant}`)
}
export {change as PUT,change as DELETE}
