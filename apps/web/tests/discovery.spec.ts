import {test,expect} from '@playwright/test'
test('signed-in shopper sees the three qualifying source listings',async({page})=>{
  await page.goto('/')
  await page.getByRole('link',{name:'Sign in to search'}).click()
  const message=page.getByLabel('What are you looking for?')
  await message.fill('I need a mechanical keyboard under Rs. 20,000 for programming.')
  await page.getByRole('button',{name:'Search products'}).click()
  await expect(page.getByRole('heading',{name:'Recommended products'})).toBeVisible({timeout:40000})
  await expect(page.getByLabel('Applied filters')).toContainText('Under LKR')
  const cards=page.locator('article')
  await expect(cards).toHaveCount(3)
  for(let n=1;n<=3;n++) {
    const card=cards.filter({has:page.getByRole('heading',{name:'Fixture mechanical keyboard '+n})})
    await expect(card).toContainText((16+n)+',000.00')
    await expect(card.getByRole('link')).toHaveAttribute('href','https://example.invalid/keyboard/'+n)
    await expect(card).toContainText(/use: programming|switch: tactile/)
  }
  if (process.env.LIVE_OPENAI_SMOKE !== '1') {
    await message.fill('provider outage')
    await page.getByRole('button',{name:'Search products'}).click()
    await expect(page.locator('main').getByRole('alert')).toContainText('Discovery is unavailable')
  }
  await page.getByRole('button',{name:'Use catalog search'}).click()
  await page.getByLabel('Product keywords').fill('unobtainium')
  await page.getByRole('button',{name:'Search products'}).click()
  await expect(page.getByText('No available products match these filters.')).toBeVisible()
  await page.getByRole('button',{name:'Sign out'}).click()
  await expect(page.getByRole('link',{name:'Sign in to search'})).toBeVisible()
})
