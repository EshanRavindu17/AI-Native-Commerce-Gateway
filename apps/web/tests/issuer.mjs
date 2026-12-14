// Loopback-only OIDC and Responses fixtures. No external credentials or merchant data.
import http from 'node:http'
import {createHash,generateKeyPairSync,randomUUID,sign} from 'node:crypto'
const issuer='http://127.0.0.1:17891', client='browser-fixture'
const redirect='http://127.0.0.1:17892/auth/callback'
const {publicKey,privateKey}=generateKeyPairSync('rsa',{modulusLength:2048})
const jwk={...publicKey.export({format:'jwk'}),kid:'fixture',use:'sig',alg:'RS256'}
const pending=new Map()
function jwt(claims) {
  const encode=x=>Buffer.from(JSON.stringify(x)).toString('base64url')
  const data=encode({alg:'RS256',kid:'fixture'})+'.'+encode({iss:issuer,sub:'fixture-shopper',iat:Math.floor(Date.now()/1000),exp:Math.floor(Date.now()/1000)+300,...claims})
  return data+'.'+sign('RSA-SHA256',Buffer.from(data),privateKey).toString('base64url')
}
http.createServer(async(req,res)=>{
 const url=new URL(req.url,issuer)
 const out=(obj,status=200)=>{res.writeHead(status,{'Content-Type':'application/json'});res.end(JSON.stringify(obj))}
 if(url.pathname.includes('.well-known')) return out({issuer,authorization_endpoint:issuer+'/authorize',token_endpoint:issuer+'/token',
   jwks_uri:issuer+'/keys',response_types_supported:['code'],subject_types_supported:['public'],id_token_signing_alg_values_supported:['RS256'],
   code_challenge_methods_supported:['S256'],token_endpoint_auth_methods_supported:['client_secret_post','client_secret_basic']})
 if(url.pathname==='/keys') return out({keys:[jwk]})
 if(url.pathname==='/authorize'){
   const q=url.searchParams
   if(q.get('redirect_uri')!==redirect||q.get('client_id')!==client||q.get('code_challenge_method')!=='S256') return out({},400)
   const code=randomUUID();pending.set(code,q)
   const dest=new URL(redirect);dest.searchParams.set('code',code);dest.searchParams.set('state',q.get('state'))
   res.writeHead(303,{location:dest.href});return res.end()
 }
 let body='';for await(const chunk of req) body+=chunk
 if(url.pathname==='/token'){
   const q=new URLSearchParams(body), saved=pending.get(q.get('code'));pending.delete(q.get('code'))
   if(!saved||createHash('sha256').update(q.get('code_verifier')??'').digest('base64url')!==saved.get('code_challenge')) return out({error:'invalid_grant'},400)
   return out({token_type:'Bearer',expires_in:300,id_token:jwt({aud:client,nonce:saved.get('nonce')}),
     access_token:jwt({aud:'catalog',scope:'catalog.read cart.write',tenant_id:'00000000-0000-0000-0000-000000000003'})})
 }
 if(url.pathname==='/responses'){
   const request=JSON.parse(body),name=request.tools[0].name
   if(request.input.includes('provider outage')) return out({},503)
   let args
   if(name==='searchProducts') args={category:'keyboard',query:'mechanical keyboard',currency:'LKR',maxPriceMinor:2000000,priceComparator:'lt',preferredAttributes:['programming']}
   else args={picks:JSON.parse(request.input).candidates.map(c=>({variantId:c.variantId,evidenceId:c.evidence[0].id}))}
   return out({status:'completed',output:[{type:'function_call',name,arguments:JSON.stringify(args)}]})
 }
 out({},404)
}).listen(17891,'127.0.0.1')
