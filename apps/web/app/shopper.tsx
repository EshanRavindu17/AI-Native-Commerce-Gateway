'use client'
import { useState, type FormEvent } from 'react'
import { Button } from '../components/ui/button'
type Filters = {category:string|null; query:string; currency:string; maxPriceMinor:number|null; priceComparator:'lt'|'lte'|null; preferredAttributes:string[]}
type Product = {variantId:string;title:string;merchantUrl:string;price:{currency:string;amountMinor:number};sourceUpdatedAt:string}
type Card = {product:Product;reason:{attribute:string;value:string}|null}
type Result = {status:string;filters:Filters|null;cards:Card[];traceId?:string}
const money = (amount:number) => new Intl.NumberFormat('en-LK',{style:'currency',currency:'LKR'}).format(amount/100)
export default function Shopper({signedIn}:{signedIn:boolean}) {
  const [message,setMessage]=useState('')
  const [manual,setManual]=useState(false)
  const [budget,setBudget]=useState('')
  const [result,setResult]=useState<Result|null>(null)
  const [pending,setPending]=useState(false)
  const [error,setError]=useState('')
  async function submit(e:FormEvent) {
    e.preventDefault()
    if (pending) return
    setPending(true); setError(''); setResult(null)
    const filters:Filters={query:message,category:null,currency:'LKR',preferredAttributes:[],
      maxPriceMinor:budget ? Math.round(Number(budget)*100):null,priceComparator:budget?'lte':null}
    try {
      const response=await fetch(manual?'/api/search':'/api/discovery',{method:'POST',headers:{'Content-Type':'application/json'},
        body:JSON.stringify(manual?filters:{message,locale:'en-LK'})})
      if (!response.ok) {
        const errors:Record<number,string>={401:'Your session expired. Sign in again.',403:'Your account needs merchant access for this search.',
          429:'Search is busy. Please try again shortly.',503:'Discovery is unavailable. Try catalog search.'}
        throw Error((errors[response.status] ?? 'Unable to search the catalog.') + (response.headers.get('x-trace-id') ? ' Reference ' + response.headers.get('x-trace-id') : ''))
      }
      const data=await response.json()
      setResult(manual?{filters,status:data.candidates.length?'catalog_only':'empty',
        cards:data.candidates.map((product:Product)=>({product,reason:null}))}:data)
    } catch (e) {setError(e instanceof Error?e.message:'Unable to search.')}
    finally {setPending(false)}
  }
  const f=result?.filters
  return <><header><strong>Merchant catalog</strong>{signedIn?<form method="post" action="/auth/logout"><Button variant="quiet">Sign out</Button></form>:<a href="/auth/login">Sign in</a>}</header>
    <main><h1>Find your next purchase.</h1><p className="intro">Search this merchant’s catalog by budget, features and use case.</p>
    {signedIn?<form onSubmit={submit} className="query"><label htmlFor="query">{manual?'Product keywords':'What are you looking for?'}</label>
      <textarea id="query" value={message} required maxLength={manual?200:2000} onChange={e=>setMessage(e.target.value)}
        placeholder={manual?'Mechanical keyboard':'A mechanical keyboard under Rs. 20,000 for programming'}/>
      {manual&&<label>Maximum price (LKR)<input type="number" min="0" step=".01" value={budget} onChange={e=>setBudget(e.target.value)}/></label>}
      <div className="controls"><Button disabled={pending}>{pending?'Searching…':'Search products'}</Button>
      <Button type="button" variant="quiet" disabled={pending} onClick={()=>{setManual(!manual);setError('');setResult(null);setMessage('')}}>{manual?'Use conversational search':'Use catalog search'}</Button></div></form>
      :<a className="action primary" href="/auth/login">Sign in to search</a>}
    <section aria-live="polite" aria-busy={pending}>{error&&<p role="alert">{error} <a href="/auth/login">Sign in</a></p>}
      {f&&<ul className="chips" aria-label="Applied filters">{[f.category,f.query,f.maxPriceMinor!==null?(f.priceComparator==='lt'?'Under ':'Up to ')+money(f.maxPriceMinor):null,...f.preferredAttributes].filter(Boolean).map((v,i)=><li key={i}>{v}</li>)}</ul>}
      {result?.status==='empty'&&<p>No available products match these filters.</p>}
      {result?.status==='clarify'&&<p>Please specify your product and budget in LKR.</p>}
      {!!result?.cards.length&&<><h2>{result.status==='recommended'?'Recommended products':'Catalog results'}</h2><div className="cards">{result.cards.map(({product:p,reason})=><article key={p.variantId}>
        <h3>{p.title}</h3><strong>{money(p.price.amountMinor)}</strong>{reason&&<p>{reason.attribute}: {reason.value}</p>}
        <small>Catalog updated {new Date(p.sourceUpdatedAt).toLocaleDateString('en-GB',{timeZone:'UTC'})}</small>
        {/^https:\/\//i.test(p.merchantUrl)&&<a href={p.merchantUrl} rel="noreferrer">View merchant listing</a>}
      </article>)}</div></>}
    </section></main></>
}
