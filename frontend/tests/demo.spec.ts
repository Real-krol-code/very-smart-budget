import { test, expect, type Page } from '@playwright/test'
import { existsSync, readFileSync } from 'node:fs'
import { parseEnv } from 'node:util'

const env = existsSync('../.env')
  ? parseEnv(readFileSync('../.env', 'utf8'))
  : ({} as Record<string, string>)
const login = 'demo@example.com'
test.skip(
  env.APP_BOOTSTRAP_USER_EMAIL !== login || env.SPRING_PROFILES_ACTIVE !== 'local',
  'Run npm run demo on a local demo profile first',
)

async function signIn(page: Page) {
  await page.goto('/')
  await page.getByLabel('Почта').fill(login)
  await page.getByLabel('Пароль', { exact: true }).fill(env.APP_BOOTSTRAP_USER_PASSWORD!)
  await page.getByRole('button', { name: 'Войти' }).click()
  await expect(page.getByText('Осталось в бюджете')).toBeVisible()
  await expect(page.getByText('Пятёрочка').first()).toBeVisible()
  await expect(
    page.getByText('Отпуск на море').or(page.getByText('Финансовая подушка')).first(),
  ).toBeAttached()
  await page.evaluate(() => document.fonts.ready)
}
async function fits(page: Page) {
  expect(await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)).toBe(0)
}
test('Страницы помещаются по ширине, у форм есть кнопка закрытия', async ({ page }, testInfo) => {
  const errors: string[] = []
  page.on('pageerror', (e) => errors.push(e.message))
  await page.goto('/')
  await page.evaluate(() => document.fonts.ready)
  await page.screenshot({ path: testInfo.outputPath('login.png') })
  await signIn(page)
  for (const width of [1440, 1024, 768, 390, 320]) {
    await page.setViewportSize({ width, height: 844 })
    await fits(page)
    await page.screenshot({
      path: testInfo.outputPath('budget-' + width + '.png'),
      fullPage: width > 780,
    })
    await page.getByRole('button', { name: 'Изменить бюджет' }).click()
    await expect(page.getByText('Распределено 100% из 100%')).toBeVisible()
    await page.getByLabel('Продукты', { exact: true }).fill('0')
    await expect(page.getByRole('button', { name: 'Сохранить бюджет' })).toBeDisabled()
    await page.getByRole('button', { name: 'Разделить поровну' }).click()
    await expect(page.getByRole('button', { name: 'Сохранить бюджет' })).toBeEnabled()
    await page.screenshot({ path: testInfo.outputPath('editor-' + width + '.png') })
    await page.getByRole('button', { name: 'Закрыть' }).click()
  }
  expect(errors).toEqual([])
})
test('Уведомления, фильтр, история, цели, выход', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 })
  await signIn(page)
  const button = (name: string) => page.getByRole('button', { name, exact: true })
  const dialog = page.getByRole('dialog')
  await button('Уведомления').click()
  await expect(page.getByRole('heading', { name: 'Центр уведомлений' })).toBeVisible()
  await page
    .getByText(/80% лимита/)
    .first()
    .click()
  await button('Операции в категории').click()
  await expect(page.getByText('Кофемания')).toBeVisible()
  await page.getByText('Кофемания').click()
  await button('История операции').click()
  await dialog.getByText('Изменение категории').first().click()
  await expect(dialog.getByText('Кафе и рестораны')).toBeVisible()
  await button('Закрыть').click()
  await button('Цели').click()
  await page.getByText('Отпуск на море').click()
  await button('Пополнить').click()
  await page.getByLabel('Сумма взноса').fill('99999999')
  await expect(button('Учесть взнос')).toBeDisabled()
  await dialog.getByText(/Весь остаток/).click()
  await expect(button('Учесть взнос')).toBeEnabled()
  await button('Закрыть').click()
  await button('Профиль').click()
  await button('Выйти из аккаунта').click()
  await expect(button('Войти')).toBeVisible()
})
