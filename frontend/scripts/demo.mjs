// Optional, local-only fixture. Never use the Postman reset on a developer database.
import { readFileSync } from 'node:fs'
import { execFileSync } from 'node:child_process'
import { parseEnv } from 'node:util'
import { fileURLToPath } from 'node:url'

const root = new URL('../../', import.meta.url)
const env = parseEnv(readFileSync(new URL('.env', root), 'utf8'))
if (env.APP_BOOTSTRAP_USER_EMAIL !== 'demo@example.com' || env.SPRING_PROFILES_ACTIVE !== 'local') {
  throw new Error('Нужен локальный bootstrap-профиль demo@example.com')
}
const api = 'http://127.0.0.1:' + Number(env.BACKEND_PORT || 8080) + '/v1'
const bank = 'http://127.0.0.1:' + Number(env.SAME_BANK_PORT || 8081)
const month = new Date().toISOString().slice(0, 7)
const external = 'frontend-demo-' + month
let token
async function request(path, body, method = body ? 'POST' : 'GET', command = path) {
  const headers = {
    'Content-Type': 'application/json',
    'Idempotency-Key': 'frontend-' + month + '-' + command,
  }
  if (token) headers.Authorization = 'Bearer ' + token
  const response = await fetch(api + path, { method, headers, body: JSON.stringify(body) })
  if (!response.ok) throw new Error(path + ' ' + response.status + ' ' + (await response.text()))
  const text = await response.text()
  return text ? JSON.parse(text) : null
}
token = (
  await request('/auth/login', {
    login: env.APP_BOOTSTRAP_USER_EMAIL,
    password: env.APP_BOOTSTRAP_USER_PASSWORD,
  })
).accessToken
const { userId } = await request('/auth/me')
if (!/^[a-f0-9-]{36}$/.test(userId)) throw new Error('Некорректный идентификатор')
function sql(input) {
  return execFileSync(
    'docker',
    [
      'compose',
      'exec',
      '-T',
      'postgres',
      'psql',
      '-XqAt',
      '-v',
      'ON_ERROR_STOP=1',
      '-U',
      env.POSTGRES_USER,
      '-d',
      env.POSTGRES_DB,
    ],
    { input, cwd: fileURLToPath(root), encoding: 'utf8' },
  ).trim()
}
const names = ['Продукты', 'Покупки', 'Кафе и рестораны', 'Транспорт', 'Развлечения', 'Здоровье']
const codes = ['5411', '5399', '5812', '4121', '7832', '5912']
const categories = names.map((name, i) => "('" + name + "','" + codes[i] + "')").join(',')
const connection = sql(`
BEGIN;
INSERT INTO categories(user_id,name,category_type,is_system,is_active)
SELECT '${userId}',v.name,'EXPENSE',false,true FROM (VALUES ${categories}) v(name,code)
WHERE NOT EXISTS(SELECT 1 FROM categories c WHERE c.user_id='${userId}' AND c.name=v.name);
INSERT INTO transaction_classification_rules(user_id,name,match_type,match_value,category_id)
SELECT c.user_id,'Демо '||v.name,'MCC_EQUALS',v.code,c.id FROM (VALUES ${categories}) v(name,code)
JOIN categories c ON c.user_id='${userId}' AND c.name=v.name
WHERE NOT EXISTS(SELECT 1 FROM transaction_classification_rules r WHERE r.user_id=c.user_id AND r.category_id=c.id AND r.match_value=v.code);
INSERT INTO bank_connections(user_id,provider_code,external_account_id,external_user_id,connection_status)
VALUES ('${userId}','SAME_BANK','${external}','${external}','ACTIVE') ON CONFLICT DO NOTHING;
SELECT id FROM bank_connections WHERE user_id='${userId}' AND external_account_id='${external}';
COMMIT;`)
const cats = await request('/categories')
const categoryId = (i) => cats.find((c) => c.name === names[i]).id
const dashboard = await request('/dashboard?month=' + month)
if (!dashboard.budget) {
  await request('/budgets', {
    month,
    plannedIncomeMinor: 10000000,
    allocations: [3000, 2300, 1200, 1500, 1000, 1000].map((shareBasisPoints, i) => ({
      categoryId: categoryId(i),
      shareBasisPoints,
    })),
  })
}
const purchases = [
  ['Пятёрочка', 1840, 0],
  ['Яндекс Go', 540, 3],
  ['Ozon', 3290, 1],
  ['Кофемания', 780, 2],
  ['ВкусВилл', 2640, 0],
  ['Аптека', 2160, 5],
  ['Кинотеатр', 1800, 4],
  ['Перекрёсток', 5280, 0],
  ['Вокруг света', 3850, 2],
  ['РЖД', 5640, 3],
  ['Самокат', 2890, 0],
  ['Lamoda', 8990, 1],
  ['Магнит', 4720, 0],
  ['Театр', 3600, 4],
  ['Сыроварня', 5580, 2],
  ['Зарплата', 100000, -1],
]
const now = new Date()
const existing = await request('/transactions?month=' + month + '&limit=100')
if (!existing.items.some((t) => t.merchant === 'Пятёрочка')) {
  for (const [i, [merchantName, amount, category]] of purchases.entries()) {
    const date = new Date(
      Date.UTC(
        now.getUTCFullYear(),
        now.getUTCMonth(),
        Math.max(1, now.getUTCDate() - Math.floor(i / 2)),
        0,
        0,
      ),
    )
    date.setUTCMinutes(
      Math.max(0, Math.min(18 * 60, now.getUTCHours() * 60 + now.getUTCMinutes()) - i * 14),
    )
    const item = {
      id: external + '-' + i,
      amount,
      currency: 'RUB',
      type: category < 0 ? 'INCOME' : 'EXPENSE',
      merchantName,
      mcc: i === 3 ? '5814' : codes[category] || '6012',
      description: merchantName,
      occurredAt: date.toISOString(),
      status: 'POSTED',
    }
    const result = await fetch(bank + '/test/users/' + external + '/transactions', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Service-Token': env.SAME_BANK_SERVICE_TOKEN },
      body: JSON.stringify(item),
    })
    if (!result.ok) throw new Error('Same Bank ' + result.status)
  }
  console.log(
    await request('/sync/bank-connections/' + connection + '?month=' + month, undefined, 'POST'),
  )
}
const { items } = await request('/transactions?month=' + month)
const coffee = items.find((t) => t.merchant === 'Кофемания' && !t.category)
if (coffee)
  await request(
    '/transactions/' + coffee.id + '/category',
    { categoryId: categoryId(2), version: coffee.version },
    'PUT',
  )
const goals = await request('/goals')
for (const [index, [name, targetMinor, amountMinor, days]] of [
  ['Отпуск на море', 18_000_000, 9_250_000, 150],
  ['Новый ноутбук', 12_500_000, 4_500_000, 220],
  ['Финансовая подушка', 30_000_000, 9_600_000, 365],
].entries()) {
  if (goals.some((g) => g.name === name)) continue
  const goal = await request(
    '/goals',
    {
      name,
      targetMinor,
      deadline: new Date(Date.now() + days * 86400000).toISOString().slice(0, 10),
    },
    'POST',
    'create-goal-' + index,
  )
  await request('/goals/' + goal.id + '/contributions', { amountMinor })
}
const data = await request('/dashboard?month=' + month)
console.log({
  month,
  transactions: items.length,
  totalSpentMinor: data.totalSpentMinor,
  uncategorized: data.uncategorizedSpentMinor,
})
