import {forward} from '../../../lib/commerce'
export async function POST(req:Request, ctx:{params:Promise<{operation:string}>}) {
  const {operation}=await ctx.params
  switch(operation) {
    case 'cart': return forward(req,'/v1/carts')
    case 'discovery': return forward(req,'/v1/discovery')
    case 'search': return forward(req,'/v1/products/search')
    default: return new Response(null,{status:404})
  }
}
