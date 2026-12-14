'use client'
import {useEffect,useState} from 'react'
import {Button} from '../components/ui/button'

export type Product = {variantId:string;title:string;merchantUrl:string;price:{currency:string;amountMinor:number};
  sourceUpdatedAt:string;evidence:{attribute:string;value:string}[]}
export const money=(amount:number)=>new Intl.NumberFormat('en-LK',{style:'currency',currency:'LKR'}).format(amount/100)
type Line={variantId:string;title:string;quantity:number;priceMinor:number;available:boolean}
type Cart={id:string;version:number;items:Line[]}

async function loadCart():Promise<Cart> {
  const response=await fetch('/api/cart',{method:'POST',headers:{'Content-Type':'application/json'}})
  if(!response.ok) throw Error('Unable to open your cart.')
  return response.json()
}

export function useCart(signedIn:boolean) {
  const [cart,setCart]=useState<Cart|null>(null)
  const [busy,setBusy]=useState(false)
  const [notice,setNotice]=useState('')
  useEffect(()=>{
    let active=true
    if(signedIn) loadCart().then(c=>{if(active)setCart(c)}).catch(()=>{if(active)setNotice('Unable to open your cart. Reload to retry.')})
    return ()=>{active=false}
  },[signedIn])
  async function change(variant:string,quantity:number) {
    if(!cart||busy) return
    setBusy(true)
    try {
      const res=await fetch(`/api/cart/${cart.id}/items/${variant}`,{method:quantity===0?'DELETE':'PUT',
        headers:{'Content-Type':'application/json','If-Match':'"'+cart.version+'"'},body:quantity===0?undefined:JSON.stringify({quantity})})
      if(res.status===412 || res.status===409) {
        setCart(await loadCart())
        setNotice(res.status===412?'Your cart changed in another tab. Review the updated cart and try again.':'The requested quantity is unavailable.')
      } else {
        if(!res.ok) throw Error()
        setCart(await res.json())
        setNotice('Cart updated.')
      }
    } catch {setNotice('Unable to update your cart. Reload to check the latest quantities.')}
    finally {setBusy(false)}
  }
  return {cart,busy,notice,change}
}

export function CartPanel({state}:{state:ReturnType<typeof useCart>}) {
  const {cart,busy,notice,change}=state
  return <section aria-label="Shopping cart"><h2>Your cart</h2><p role="status">{notice}</p>
    {cart?.items.length===0&&<p>Your cart is empty.</p>}
    {cart?.items.map(item=><div className="cart-line" key={item.variantId}><strong>{item.title}</strong>
      <span>{money(item.priceMinor)} each · Quantity {item.quantity}</span>{!item.available&&<span>Quantity unavailable</span>}
      <div className="controls"><Button variant="quiet" disabled={busy||item.quantity<=1} aria-label={'Decrease quantity of '+item.title} onClick={()=>change(item.variantId,item.quantity-1)}>−</Button>
      <Button variant="quiet" disabled={busy||item.quantity>=999} aria-label={'Increase quantity of '+item.title} onClick={()=>change(item.variantId,item.quantity+1)}>+</Button>
      <Button variant="quiet" disabled={busy} aria-label={'Remove '+item.title} onClick={()=>change(item.variantId,0)}>Remove</Button></div></div>)}
  </section>
}

export function Comparison({products}:{products:Product[]}) {
  if(products.length===0) return null
  const attributes=Array.from(new Set(products.flatMap(p=>p.evidence.map(e=>e.attribute)))).sort()
  return <section aria-label="Product comparison"><h2>Compare products</h2>
    {products.length===1?<p>Select another product to compare.</p>:<div className="comparison" tabIndex={0} aria-label="Scroll comparison table"><table>
      <caption>Selected catalog variants</caption><thead><tr><th scope="col">Feature</th>{products.map(p=><th scope="col" key={p.variantId}>{p.title}</th>)}</tr></thead>
      <tbody><tr><th scope="row">Price</th>{products.map(p=><td key={p.variantId}>{money(p.price.amountMinor)}</td>)}</tr>
      {attributes.map(a=><tr key={a}><th scope="row">{a}</th>{products.map(p=><td key={p.variantId}>{p.evidence.find(e=>e.attribute===a)?.value??'Not listed'}</td>)}</tr>)}</tbody>
    </table></div>}</section>
}
