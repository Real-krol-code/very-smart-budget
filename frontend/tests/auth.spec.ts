import { expect, test } from '@playwright/test'

test('Регистрация проверяет пароль, отправляет данные и показывает конфликт почты', async ({ page }) => {
  const email = 'Preview@example.test'
  const password = 'ExamplePassword123'
  const requests: object[] = []
  await page.route('**/v1/auth/register', async (route) => {
    requests.push(route.request().postDataJSON())
    await route.fulfill({
      status: 409,
      json: {
        code: 'EMAIL_ALREADY_EXISTS',
        message: 'Эта почта уже зарегистрирована. Войдите в аккаунт.',
      },
    })
  })

  await page.setViewportSize({ width: 360, height: 800 })
  await page.goto('/')
  await page.getByRole('button', { name: 'Создать аккаунт' }).click()
  await expect(page.getByRole('heading', { name: 'Создать аккаунт' })).toBeVisible()
  await page.getByRole('textbox', { name: 'Почта' }).fill(email)
  const passwordInput = page.locator('[name="password"]')
  const confirmation = page.getByLabel('Повторите пароль')
  const submit = page.getByRole('button', { name: 'Зарегистрироваться' })

  const tooManyBytes = 'я'.repeat(37)
  await passwordInput.fill(tooManyBytes)
  await confirmation.fill(tooManyBytes)
  await submit.click()
  await expect(page.getByRole('alert')).toContainText('не более 72 байт')

  await passwordInput.fill(password)
  await confirmation.fill('DifferentPassword123')
  await submit.click()
  await expect(page.getByRole('alert')).toHaveText('Пароли не совпадают')
  expect(requests).toEqual([])

  await confirmation.fill(password)
  await submit.click()
  await expect(page.getByRole('alert')).toContainText('Эта почта уже зарегистрирована')
  expect(requests).toEqual([{ email: email.toLowerCase(), password }])

  await page.getByRole('button', { name: 'Уже есть аккаунт? Войти' }).click()
  await expect(page.getByRole('heading', { name: 'Вход в бюджет' })).toBeVisible()
  await expect(page.getByRole('textbox', { name: 'Почта' })).toHaveValue(email)
  await expect(passwordInput).toHaveValue('')
})
