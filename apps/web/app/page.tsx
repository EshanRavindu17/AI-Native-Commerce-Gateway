import { session } from '../lib/session'
import Shopper from './shopper'
export const dynamic = 'force-dynamic'
export default async function Page() {
  return <Shopper signedIn={Boolean(await session())}/>
}
