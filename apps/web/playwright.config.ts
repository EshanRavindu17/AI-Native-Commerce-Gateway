import {defineConfig} from '@playwright/test'
const env={WEB_ORIGIN:'http://127.0.0.1:17892',COMMERCE_URL:'http://127.0.0.1:17893',CATALOG_ISSUER:'http://127.0.0.1:17891',
  CATALOG_AUDIENCE:'catalog',OIDC_CLIENT_ID:'browser-fixture',OIDC_CLIENT_SECRET:'test-only'}
const commerce = process.env.LIVE_OPENAI_SMOKE === '1' ? 'java -jar target/commerce-0.1.0-SNAPSHOT.jar' :
  'java -Dloader.main=commerce.gateway.BrowserFixtureApplication -Dloader.path=target/test-classes -cp target/commerce-0.1.0-SNAPSHOT.jar org.springframework.boot.loader.launch.PropertiesLauncher'
export default defineConfig({testDir:'./tests',workers:1,timeout:75000,use:{baseURL:env.WEB_ORIGIN,channel:process.env.BROWSER_CHANNEL},
  webServer:[
    {command:'node tests/issuer.mjs',url:env.CATALOG_ISSUER+'/.well-known/openid-configuration',env},
    {command:commerce+' --server.address=127.0.0.1 --server.port=17893',cwd:'../../services/commerce',port:17893,env,timeout:60000},
    {command:'npm run start -- -H 127.0.0.1 -p 17892',url:env.WEB_ORIGIN,env}]})
