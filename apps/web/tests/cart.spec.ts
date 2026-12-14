import {test,expect} from '@playwright/test'

test('compare catalog evidence and recover from a stale cart edit',async({page,context})=>{
  await page.goto('/')
  await page.getByRole('link',{name:'Sign in to search'}).click()
  await page.getByRole('button',{name:'Use catalog search'}).click()
  await page.getByLabel('Product keywords').fill('keyboard')
  await page.getByRole('button',{name:'Search products'}).click()
  const title='Fixture mechanical keyboard 1'
  await page.getByRole('checkbox',{name:'Compare '+title,exact:true}).check()
  await page.getByRole('checkbox',{name:'Compare Fixture mechanical keyboard 2',exact:true}).check()
  const table=page.getByRole('table',{name:'Selected catalog variants'})
  await expect(table.getByRole('row',{name:/switch/})).toContainText('tactile')
  await expect(table.getByRole('row',{name:/Price/})).toContainText('17,000.00')
  await page.locator('article').filter({has:page.getByRole('heading',{name:title,exact:true})}).getByRole('button',{name:'Add to cart'}).click()
  const second=await context.newPage()
  await second.goto('/')
  const increase={name:'Increase quantity of '+title}
  await expect(second.getByRole('button',increase)).toBeEnabled()
  await page.getByRole('button',increase).click()
  await expect(page.getByLabel('Shopping cart')).toContainText('Quantity 2')
  await second.getByRole('button',increase).click()
  await expect(second.getByLabel('Shopping cart')).toContainText('Your cart changed in another tab')
  await expect(second.getByLabel('Shopping cart')).toContainText('Quantity 2')
  await second.getByRole('button',{name:'Remove '+title}).click()
  await expect(second.getByLabel('Shopping cart')).toContainText('Your cart is empty')
  await page.reload()
  await expect(page.getByLabel('Shopping cart')).toContainText('Your cart is empty')
})
