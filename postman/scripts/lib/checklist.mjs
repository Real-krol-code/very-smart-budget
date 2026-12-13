/**
 * checklist.mjs — генерация Markdown-артефакта чек-листа.
 *
 * Источник правды — сами коллекции: названия шагов, методы, endpoint'ы,
 * assert'ы, предусловия (pre-request скрипты) и переменные окружения.
 * Результат: QA art/Postman_Checklist.md (один файл со всеми чек-листами).
 */

import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname } from 'node:path';

// ---------------------------------------------------------------------------
// Разбор коллекций
// ---------------------------------------------------------------------------

function scriptsOf(item) {
  const prerequest = [];
  const test = [];
  for (const event of item.event ?? []) {
    const target = event.listen === 'test' ? test : event.listen === 'prerequest' ? prerequest : null;
    if (!target) continue;
    for (const line of event.script?.exec ?? []) target.push(line);
  }
  return { prerequest, test };
}

function matchAll(text, regex) {
  const result = [];
  let match;
  while ((match = regex.exec(text)) !== null) result.push(match);
  return result;
}

function envSets(lines) {
  const vars = [];
  for (const line of lines) {
    for (const match of matchAll(line, /pm\.environment\.set\(\s*["']([^"']+)["']/g)) vars.push(match[1]);
  }
  return vars;
}

function envGets(lines) {
  const vars = [];
  for (const line of lines) {
    for (const match of matchAll(line, /pm\.environment\.get\(\s*["']([^"']+)["']/g)) vars.push(match[1]);
  }
  return vars;
}

function throwsFrom(lines) {
  const messages = [];
  for (const line of lines) {
    for (const match of matchAll(line, /throw new Error\(\s*["'`]([^"'`]+)["'`]/g)) messages.push(match[1]);
  }
  return messages;
}

function assertionsOf(lines) {
  const assertions = [];
  for (const line of lines) {
    for (const match of matchAll(line, /pm\.test\(\s*["']([^"']+)["']/g)) assertions.push(match[1]);
    for (const match of matchAll(line, /pm\.test\(\s*`([^`]+)`/g)) assertions.push(match[1]);
  }
  return assertions;
}

function expectedCodesOf(assertions, prefix) {
  const codes = new Set();
  for (const assertion of assertions) {
    const explicit = /(?:status\(|HTTP\s+)(\d{3})/.exec(assertion);
    if (explicit) {
      codes.add(Number(explicit[1]));
      continue;
    }
    const loose = /\b(20[0-9]|4[0-9]{2})\b/.exec(assertion);
    if (loose) codes.add(Number(loose[1]));
  }
  // Health-check не проверяет код явно, но подразумевает 200.
  if (codes.size === 0 && prefix === '00') codes.add(200);
  return [...codes].sort();
}

function placeholdersOf(item) {
  const request = item.request ?? {};
  const pieces = [];
  if (typeof request.url === 'string') pieces.push(request.url);
  else {
    pieces.push(request.url?.raw ?? '');
    for (const part of request.url?.query ?? []) pieces.push(String(part.value ?? ''));
    for (const segment of request.url?.path ?? []) pieces.push(String(segment));
  }
  for (const header of request.header ?? []) pieces.push(String(header.value ?? ''));
  if (typeof request.body?.raw === 'string') pieces.push(request.body.raw);
  if (Array.isArray(request.body?.urlencoded)) {
    for (const entry of request.body.urlencoded) pieces.push(`${entry.key}=${entry.value}`);
  }
  if (request.auth?.bearer?.token) pieces.push(request.auth.bearer.token);

  const vars = [];
  for (const match of matchAll(pieces.join(' '), /\{\{\s*([^}]+?)\s*\}\}/g)) {
    const name = match[1].trim();
    if (!name.startsWith('$')) vars.push(name);
  }
  return vars;
}

function endpointOf(item) {
  const request = item.request ?? {};
  const raw = typeof request.url === 'string' ? request.url : request.url?.raw ?? '';
  return raw
    .replace(/^\{\{\s*baseUrl\s*\}\}/, '')
    .replace(/^\{\{\s*sameBankBaseUrl\s*\}\}/, '')
    .replace(/^\{\{\s*[A-Za-z0-9_]+\s*\}\}/, '') || raw;
}

function descriptionOf(collectionDoc) {
  const description = collectionDoc.info?.description ?? '';
  return String(description)
    .replace(/\r?\n+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

// Названия коллекций уже начинаются с номера («04 — POST /v1/goals»),
// в чек-листе номер выводится отдельной колонкой — убираем дублирование.
function titleOf(collection) {
  const name = collection.name ?? '';
  return name.replace(new RegExp(`^${collection.prefix}\\s*[—-]\\s*`), '') || name;
}

// ---------------------------------------------------------------------------
// Основная сборка
// ---------------------------------------------------------------------------

export function collectChecklist({ collections }) {
  const parsed = collections.map((collection) => ({
    ...collection,
    doc: JSON.parse(readFileSync(collection.path, 'utf8').replace(/^\uFEFF/, '')),
  }));

  // Глобальные «первые писатели» переменных и писатели внутри каждой коллекции:
  // для зависимости важнее ближайший производитель в той же коллекции.
  const producers = new Map();
  const collectionProducers = new Map();

  for (const collection of parsed) {
    const local = new Map();
    collectionProducers.set(collection.prefix, local);
    const items = collection.doc.item ?? [];
    items.forEach((item, index) => {
      if (item.item) return; // папки не поддерживаются: плоская структура
      const { prerequest, test } = scriptsOf(item);
      for (const variable of [...envSets(prerequest), ...envSets(test)]) {
        const info = {
          prefix: collection.prefix,
          collection: collection.name,
          stepIndex: index,
          step: item.name ?? `шаг ${index + 1}`,
        };
        if (!local.has(variable)) local.set(variable, info);
        if (!producers.has(variable)) producers.set(variable, info);
      }
    });
  }

  const rows = [];

  for (const collection of parsed) {
    const items = (collection.doc.item ?? []).filter((item) => !item.item);
    const local = collectionProducers.get(collection.prefix);
    const collectionTitle = titleOf(collection);

    items.forEach((item, index) => {
      const { prerequest, test } = scriptsOf(item);
      const assertions = assertionsOf(test);
      const writes = [...new Set([...envSets(prerequest), ...envSets(test)])];
      const reads = [...new Set([...envGets(prerequest), ...envGets(test), ...placeholdersOf(item)])].filter(
        (variable) => !writes.includes(variable),
      );

      const dependsOn = new Set();
      const sameCollectionDeps = new Set();
      for (const variable of reads) {
        const sameCollection = local.get(variable);
        if (sameCollection && sameCollection.stepIndex < index) {
          sameCollectionDeps.add(`${sameCollection.stepIndex + 1}. ${sameCollection.step}`);
          continue;
        }
        const producer = producers.get(variable);
        if (producer && producer.prefix !== collection.prefix) {
          dependsOn.add(producer.prefix);
        }
      }

      const prerequisites = throwsFrom(prerequest);
      if (reads.includes('connectionId')) {
        prerequisites.push('SQL-набор данных: активная запись bank_connections (connectionId)');
      }
      if (collection.prefix === '11' || collection.prefix === '12') {
        prerequisites.push('Не менее двух активных EXPENSE-категорий (SQL 00_prepare_dataset.sql)');
      }
      if (collection.prefix === '12' || collection.prefix === '14') {
        prerequisites.push('Бюджет текущего месяца ещё не создан (иначе 02_reset_qa_data.sql)');
      }
      if (collection.prefix === '07') {
        prerequisites.push('Свежий goalId: перед повтором выполнить коллекцию 04');
      }

      rows.push({
        id: `PM-${collection.prefix}-${String(index + 1).padStart(2, '0')}`,
        prefix: collection.prefix,
        collection: collectionTitle,
        collectionFullName: collection.name,
        collectionFile: collection.file,
        step: item.name ?? `шаг ${index + 1}`,
        method: item.request?.method ?? '',
        endpoint: endpointOf(item),
        expectedCodes: expectedCodesOf(assertions, collection.prefix),
        assertions,
        prerequisites: [...new Set(prerequisites)],
        dependsOn: [...dependsOn].sort((a, b) => Number(a) - Number(b)),
        sameCollectionDeps: [...sameCollectionDeps],
        writes,
        blocking: collection.prefix === '00' || (collection.prefix === '01' && writes.includes('token')),
      });
    });
  }

  const collectionsMeta = parsed.map((collection) => {
    const items = (collection.doc.item ?? []).filter((item) => !item.item);
    const collectionRows = rows.filter((row) => row.prefix === collection.prefix);
    return {
      prefix: collection.prefix,
      name: collection.name,
      title: titleOf(collection),
      file: collection.file,
      description: descriptionOf(collection.doc),
      requests: items.length,
      assertions: collectionRows.reduce((sum, row) => sum + row.assertions.length, 0),
      dependsOn: [...new Set(collectionRows.flatMap((row) => row.dependsOn))].sort(
        (a, b) => Number(a) - Number(b),
      ),
      blocking: collectionRows.some((row) => row.blocking),
    };
  });

  return { rows, collections: collectionsMeta };
}

// ---------------------------------------------------------------------------
// Статические разделы (SQL, CI, переменные)
// ---------------------------------------------------------------------------

function sqlChecklist() {
  return [
    {
      id: 'SQL-01',
      title: 'Flyway-миграции применены',
      purpose: 'Схема БД соответствует ветке (V1–V10), иначе API-тесты бессмысленны.',
      statement: `SELECT installed_rank, version, description, success
FROM flyway_schema_history
ORDER BY installed_rank;`,
      verify: 'Все миграции V1…V10 имеют success = true.',
      blocking: 'да',
    },
    {
      id: 'SQL-02',
      title: 'Bootstrap-пользователь существует и ACTIVE',
      purpose: 'Postman логинится под APP_BOOTSTRAP_USER_EMAIL; без пользователя коллекция 01 упадёт.',
      statement: `SELECT id, email, account_status
FROM users
WHERE lower(email) = lower('admin@example.com');`,
      verify: 'Ровно одна строка, account_status = ACTIVE.',
      blocking: 'да',
    },
    {
      id: 'SQL-03',
      title: 'Две активные EXPENSE-категории',
      purpose: 'POST /v1/categories отсутствует; категории нужны для бюджетов и PUT категории транзакции.',
      statement: `-- выполняется автоматически: postman/sql/00_prepare_dataset.sql
INSERT INTO categories (user_id, name, category_type, is_system, is_active)
SELECT u.id, 'QA Groceries', 'EXPENSE', FALSE, TRUE
FROM users u
WHERE lower(u.email) = lower('admin@example.com')
  AND NOT EXISTS (SELECT 1 FROM categories c
                  WHERE c.user_id = u.id
                    AND lower(c.name) = lower('QA Groceries'));`,
      verify: '>= 2 активные пользовательские категории EXPENSE (QA Groceries, QA Transport).',
      blocking: 'да',
    },
    {
      id: 'SQL-04',
      title: 'Активное подключение SAME_BANK',
      purpose: 'Синхронизация (коллекция 08) требует bank_connections с external_user_id = ext-user-1.',
      statement: `-- выполняется автоматически: postman/sql/00_prepare_dataset.sql
INSERT INTO bank_connections (user_id, provider_code, external_account_id,
                              external_user_id, connection_status)
SELECT u.id, 'SAME_BANK', 'ext-user-1', 'ext-user-1', 'ACTIVE'
FROM users u
WHERE lower(u.email) = lower('admin@example.com')
ON CONFLICT (user_id, provider_code, external_account_id)
DO UPDATE SET external_user_id = EXCLUDED.external_user_id,
              connection_status = 'ACTIVE',
              updated_at = CURRENT_TIMESTAMP;`,
      verify: 'Одна ACTIVE-строка; её id автоматически попадает в Postman-переменную connectionId.',
      blocking: 'да',
    },
    {
      id: 'SQL-05',
      title: 'Набор данных проходит проверку 01_verify_dataset.sql',
      purpose: 'Единая проверка всех предусловий перед прогоном; падает с понятной ошибкой.',
      statement: '-- postman/sql/01_verify_dataset.sql\n-- запускается оркестратором автоматически',
      verify: 'Все строки checks = PASS, скрипт завершается с кодом 0.',
      blocking: 'да',
    },
    {
      id: 'SQL-06',
      title: 'Сброс QA-данных перед повторным прогоном',
      purpose: 'Коллекция 07 завершает цель, 12 создаёт бюджет месяца — повтор без сброса даст 409.',
      statement: `-- postman/sql/02_reset_qa_data.sql (запускается с флагом --reset)
DELETE FROM budgets WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'));
DELETE FROM savings_goals
 WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'))
   AND name = 'QA накопительная цель';`,
      verify: 'Удалены только бюджеты и QA-цели указанного пользователя; транзакции и подключение сохранены.',
      blocking: 'нет (нужен для повторного прогона)',
    },
    {
      id: 'SQL-07',
      title: 'Транзакции импортированы после синхронизации',
      purpose: 'Коллекции 09–11 требуют минимум одну транзакцию в текущем UTC-месяце.',
      statement: `SELECT count(*) AS qa_transactions
FROM transactions
WHERE user_id = (SELECT id FROM users WHERE lower(email) = lower('admin@example.com'))
  AND occurred_at >= date_trunc('month', CURRENT_TIMESTAMP AT TIME ZONE 'UTC') AT TIME ZONE 'UTC'
  AND occurred_at < (date_trunc('month', CURRENT_TIMESTAMP AT TIME ZONE 'UTC') + interval '1 month') AT TIME ZONE 'UTC';`,
      verify: 'После коллекции 08 — 120 импортированных demo-операций.',
      blocking: 'да (после 08)',
    },
  ];
}

function pipelineChecklist() {
  return [
    {
      stage: 'Триггер',
      check: 'Workflow .github/workflows/postman-newman.yml запускается на каждый push и pull_request',
      expected: 'В Actions появляется запуск «Postman E2E (newman)»',
      artifact: '—',
    },
    {
      stage: 'Зависимости',
      check: 'Node.js 22 + `npm ci` в каталоге postman, newman установлен',
      expected: 'Шаг завершён, newman доступен оркестратору',
      artifact: '—',
    },
    {
      stage: 'Проверка скриптов',
      check: '`npm run check:collections` — синтаксис test/prerequest-скриптов и отсутствие зарезервированных имён песочницы (`data`, `request`, `response`…)',
      expected: 'Проблем нет; иначе пайплайн падает до сборки стека',
      artifact: '—',
    },
    {
      stage: '.env',
      check: 'Скопирован .env.example, сгенерирован JWT_SECRET_BASE64 (>= 32 байта); POSTGRES_*, APP_BOOTSTRAP_*, SPRING_PROFILES_ACTIVE=local, SAME_BANK_SERVICE_TOKEN — из примера',
      expected: 'docker compose config проходит без ошибок интерполяции',
      artifact: '—',
    },
    {
      stage: 'Стек',
      check: '`docker compose up -d --wait postgres same-bank backend`',
      expected: 'postgres/same-bank/backend в состоянии healthy, порты 8080/8081 отвечают',
      artifact: 'логи контейнеров при падении',
    },
    {
      stage: 'SQL-набор',
      check: 'Оркестратор выполняет 00_prepare_dataset.sql и 01_verify_dataset.sql, забирает connectionId',
      expected: 'SQL завершён, connectionId подставлен в Postman Environment',
      artifact: 'stdout SQL в логе шага',
    },
    {
      stage: 'Прогон',
      check: 'Коллекции запускаются строго по возрастанию числового префикса (00 → 16), состояние передаётся через exported environment',
      expected: 'Все 17 коллекций отработали; token/goalId/budgetId доступны следующим шагам',
      artifact: 'raw/*.json, junit/*.xml',
    },
    {
      stage: 'Отчёт',
      check: 'Сгенерированы report.html, junit.xml, summary.md, result.json',
      expected: 'Отчёт открывается локально, JUnit валиден, сводка добавлена в GitHub Step Summary',
      artifact: 'postman-newman-report (14 дней)',
    },
    {
      stage: 'Очистка',
      check: '`docker compose down -v` выполняется всегда',
      expected: 'Контейнеры и volume удалены, раннер чистый',
      artifact: '—',
    },
  ];
}

const VARIABLE_NOTES = {
  baseUrl: { producer: 'CI / --base-url', note: 'Базовый URL backend' },
  sameBankBaseUrl: { producer: 'CI / --same-bank-url', note: 'Базовый URL эмулятора Same Bank' },
  login: { producer: 'CI / .env (APP_BOOTSTRAP_USER_EMAIL)', note: 'Email QA-пользователя' },
  loginUpper: { producer: 'статическое значение', note: 'Тот же email в верхнем регистре для теста регистронезависимости' },
  password: { producer: 'CI / .env (APP_BOOTSTRAP_USER_PASSWORD)', note: 'Пароль bootstrap-пользователя' },
  token: { producer: 'коллекция 01', note: 'JWT, выдаётся при логине' },
  authenticatedUserId: { producer: 'коллекция 02', note: 'id текущего пользователя' },
  goalId: { producer: 'коллекция 04', note: 'id созданной цели' },
  contributionId: { producer: 'коллекция 07', note: 'id взноса' },
  month: { producer: 'pre-request коллекций 08/09/15/16', note: 'Текущий UTC-месяц YYYY-MM' },
  transactionId: { producer: 'коллекция 09', note: 'Первая транзакция из списка' },
  transactionVersion: { producer: 'коллекции 09/10/11', note: 'Версия транзакции для optimistic locking' },
  transactionVersionBeforeChange: { producer: 'коллекция 11', note: 'Версия до изменения — для проверки 409' },
  transactionCategoryId: { producer: 'коллекции 09/10/11', note: 'Текущая категория транзакции' },
  firstCategoryId: { producer: 'коллекция 03', note: 'Первая EXPENSE-категория' },
  secondCategoryId: { producer: 'коллекция 03', note: 'Вторая EXPENSE-категория' },
  categoryId: { producer: 'коллекция 11', note: 'Категория, назначаемая транзакции/бюджету' },
  otherCategoryId: { producer: 'не используется', note: 'Резерв' },
  budgetMonth: { producer: 'пре-request коллекции 12', note: 'Текущий UTC-месяц бюджета' },
  createBudgetIdempotencyKey: { producer: 'пре-request коллекции 12', note: 'GUID для Idempotency-Key' },
  budgetId: { producer: 'коллекция 12', note: 'id созданного бюджета' },
  budgetVersion: { producer: 'коллекции 12/13/14', note: 'Версия бюджета' },
  budgetVersionBeforeUpdate: { producer: 'коллекция 14', note: 'Версия до PUT — для проверки 409' },
  connectionId: { producer: 'SQL 00_prepare_dataset.sql', note: 'id активного подключения SAME_BANK' },
  externalUserId: { producer: 'CI / --external-user-id', note: 'Внешний пользователь Same Bank (ext-user-1)' },
  sameBankToken: { producer: 'CI / .env (SAME_BANK_SERVICE_TOKEN)', note: 'X-Service-Token для Same Bank' },
  sameBankCursor: { producer: 'коллекция 15', note: 'nextCursor первой страницы' },
  sameBankFirstIds: { producer: 'коллекция 15', note: 'id первой страницы — для проверки пагинации' },
  syncRunId: { producer: 'коллекция 08', note: 'id запуска синхронизации' },
  bankOperationAt: { producer: 'пре-request коллекции 16', note: 'occurredAt тестовой операции' },
};

function variablesChecklist(environment) {
  const values = environment?.values ?? [];
  return values.map((entry) => {
    const note = VARIABLE_NOTES[entry.key] ?? { producer: '—', note: '' };
    return {
      key: entry.key,
      defaultValue: entry.value === '' ? '(пусто)' : String(entry.value),
      producer: note.producer,
      note: note.note,
      filledAutomatically: !['PASTE_UUID_FROM_SQL', ''].includes(String(entry.value)),
    };
  });
}

// ---------------------------------------------------------------------------
// Рендер Markdown-артефакта
// ---------------------------------------------------------------------------

function mdEscape(value) {
  return String(value ?? '—')
    .replace(/\|/g, '\\|')
    .replace(/\r?\n/g, ' ');
}

function fence(value) {
  return ['```sql', String(value ?? '').trimEnd(), '```'].join('\n');
}

function formatRunDuration(ms) {
  const seconds = (Number(ms) || 0) / 1000;
  if (seconds < 60) return `${seconds.toFixed(1)} с`;
  return `${Math.floor(seconds / 60)} мин ${Math.round(seconds % 60)} с`;
}

function buildResultLookup(results) {
  const byId = new Map();
  const byName = new Map();
  for (const collection of results?.collections ?? []) {
    (collection.requests ?? []).forEach((request, index) => {
      byId.set(`PM-${collection.prefix}-${String(index + 1).padStart(2, '0')}`, request);
      const key = `${collection.prefix}|${request.name}`;
      if (!byName.has(key)) byName.set(key, request);
    });
  }
  return { byId, byName };
}

function resultOf(row, lookup) {
  if (!lookup) return null;
  return lookup.byName.get(`${row.prefix}|${row.step}`) ?? lookup.byId.get(row.id) ?? null;
}

function resultComment(result) {
  if (!result || result.passed) return '';
  const parts = [...(result.errors ?? [])];
  for (const assertion of result.assertions ?? []) {
    if (!assertion.ok) {
      parts.push(`${assertion.name}${assertion.error ? `: ${assertion.error}` : ''}`);
    }
  }
  const text = parts.join('; ');
  return text.length > 180 ? `${text.slice(0, 177)}…` : text;
}

function renderChecklist({
  rows,
  collections,
  environment,
  generatedAt,
  sourcePath,
  results,
  resultsPath,
  resultsRelative,
}) {
  const sql = sqlChecklist();
  const pipeline = pipelineChecklist();
  const variables = variablesChecklist(environment);
  const lookup = buildResultLookup(results);
  const runLabel = resultsPath ? String(resultsPath).split(/[\\/]/).filter(Boolean).pop() : '—';
  const stats = {
    collections: collections.length,
    requests: rows.length,
    assertions: rows.reduce((sum, row) => sum + row.assertions.length, 0),
  };

  const L = [];
  const line = (text = '') => L.push(text);

  // --- Шапка ---------------------------------------------------------------
  line('# Postman — чек-лист коллекции Finance App');
  line();
  line(
    '> **Артефакт:** чек-листы API-коллекций Postman, подготовки набора данных PostgreSQL, ' +
      'CI-пайплайна, а также журналы ручного прогона и дефектов.',
  );
  line('>');
  line(
    `> **Источник:** \`${sourcePath}\` — **${stats.collections}** коллекций, ` +
      `**${stats.requests}** запросов, **${stats.assertions}** проверок.`,
  );
  line(`> **Сгенерировано:** ${generatedAt} (UTC).`);
  if (results) {
    const totals = results.totals ?? {};
    line('>');
    line(
      `> **Результаты прогона:** \`${runLabel}\` — **${results.status ?? '—'}** · ` +
        `${totals.collections ?? 0} коллекций · ${totals.requests ?? 0} запросов · ` +
        `${totals.assertions ?? 0} проверок · упало: ${totals.failedAssertions ?? 0} · ` +
        `${formatRunDuration(totals.durationMs)}.`,
    );
    line(
      `> **Окружение:** \`${results.environmentName ?? '—'}\` · baseUrl \`${results.baseUrl ?? '—'}\` · ` +
        `connectionId \`${results.dataset?.connectionId ?? '—'}\` · прогон ${results.generatedAt ?? '—'}.`,
    );
  }
  line('>');
  line(
    '> Файл генерируется автоматически из коллекций и переменных окружения. ' +
      'Для ручного заполнения используйте чекбоксы и журналы (разделы 8–9). ' +
      'Для обновления после правок коллекций: `npm run checklist`.',
  );
  if (results) {
    line(
      '> Статусы ниже заполнены из результата автоматического прогона; ' +
        `перегенерировать с результатами: \`npm run checklist -- --results ${String(resultsRelative ?? runLabel).replace(/\\/g, '/')}\`.`,
    );
  }
  line();

  // --- 1. Назначение -------------------------------------------------------
  line('## 1. Назначение и как пользоваться');
  line();
  line(
    'Документ описывает полный набор проверок системы Finance App (ветка `featue/goals`) и служит ' +
      'чек-листом для ручного приёмочного прогона. Автоматический аналог — `npm run qa`: ' +
      'он сам готовит набор данных, запускает коллекции в порядке номеров и формирует отчёт newman.',
  );
  line();
  line('1. Подготовьте окружение по `01_RUN_SYSTEM.md` и набор данных по разделу 4 (или `npm run qa`).');
  line('2. Запускайте коллекции **строго по возрастанию номера**: каждая следующая использует переменные предыдущей.');
  line('3. Отмечайте шаги в разделе 5: `[x]` — прошёл, `[ ]` — не выполнен или упал.');
  line('4. Заполните журнал ручного прогона (раздел 8): фактический код, статус, комментарий.');
  line('5. При падении заведите дефект по шаблону из раздела 9 со ссылкой на ID шага.');
  line('6. Сверьте результат с критериями приёмки (раздел 11).');
  line();
  line('| Что нужно | Команда |');
  line('|---|---|');
  line('| Полный цикл «как в CI» (стек + прогон) | `cd postman && npm run ci` |');
  line('| Полный автоматический прогон (стек уже поднят) | `cd postman && npm run qa -- --reset` |');
  line('| Только SQL-набор данных | `npm run qa:dataset` |');
  line('| Только коллекции (данные готовы) | `npm run qa:test` |');
  line('| Короткий smoke (00–02) | `npm run qa -- --only 00,01,02` |');
  line('| Порядок запуска коллекций | `npm run qa:list` |');
  line('| Перегенерировать этот файл | `npm run checklist` |');
  line();
  line('Подробности автоматизации — `postman/03_AUTOMATION.md`.');
  line();

  // --- 2. Легенда ----------------------------------------------------------
  line('## 2. Легенда статусов');
  line();
  line('| Статус | Значение |');
  line('|---|---|');
  line('| `PASS` | Все проверки шага прошли |');
  line('| `FAIL` | Есть упавшая проверка или запрос |');
  line('| `BLOCKED` | Шаг нельзя выполнить из-за предусловия или предыдущего падения |');
  line('| `SKIP` | Шаг намеренно не выполнялся (фильтр, окружение, договорённость) |');
  line('| `НЕ ЗАПУЩЕН` | Шаг ещё не выполнялся |');
  line();

  // --- 3. Сводка -----------------------------------------------------------
  line('## 3. Сводка по коллекциям');
  line();
  line('| № | Коллекция | Запросов | Проверок | Зависит от | Блокирующая |');
  line('|---:|---|---:|---:|---|---|');
  for (const collection of collections) {
    line(
      `| ${collection.prefix} | ${mdEscape(collection.title)} | ${collection.requests} | ` +
        `${collection.assertions} | ${collection.dependsOn.length ? collection.dependsOn.join(', ') : '—'} | ` +
        `${collection.blocking ? 'да' : 'нет'} |`,
    );
  }
  line();
  line(
    '«Зависит от» — коллекции, которые должны выполниться раньше, чтобы шаг получил нужные ' +
      'переменные окружения. Блокирующие коллекции (00, 01) останавливают прогон: без JWT остальные шаги бессмысленны.',
  );
  line();

  // --- 4. SQL --------------------------------------------------------------
  line('## 4. Набор данных (SQL)');
  line();
  line(
    'В ветке нет API создания категорий и банковского подключения, поэтому предусловия создаются ' +
      'напрямую в PostgreSQL. Скрипты лежат в `postman/sql/`, ручная инструкция — `02_TEST_DATA_SETUP.md`.',
  );
  line();
  line('### 4.1. Чек-лист подготовки данных');
  line();
  line('| ID | Проверка | Ожидаемый результат | Блокирующая | Статус |');
  line('|---|---|---|---|---|');
  for (const item of sql) {
    line(
      `| ${item.id} | ${mdEscape(item.title)} | ${mdEscape(item.verify)} | ${mdEscape(item.blocking)} |  |`,
    );
  }
  line();
  line('### 4.2. SQL и проверки');
  line();
  for (const item of sql) {
    line(`#### ${item.id} — ${item.title}`);
    line();
    line(`**Назначение:** ${mdEscape(item.purpose)}`);
    line();
    line('**SQL / команда:**');
    line();
    line(fence(item.statement));
    line();
    line(`**Ожидаемый результат:** ${mdEscape(item.verify)}`);
    line();
    line(`**Блокирующая:** ${mdEscape(item.blocking)}`);
    line();
  }
  line('### 4.3. Параметры подготовки');
  line();
  line('| Параметр psql | Значение по умолчанию | Источник |');
  line('|---|---|---|');
  line('| `:qa_email` | `admin@example.com` | переменная Postman `login`, флаг `--login`, `QA_LOGIN` |');
  line('| `:external_user_id` | `ext-user-1` | флаг `--external-user-id`, `QA_EXTERNAL_USER_ID` |');
  line();
  line(
    'Оркестратор выполняет `00_prepare_dataset.sql`, затем `01_verify_dataset.sql`, после чего сам ' +
      'читает `connectionId` из `bank_connections` и подставляет его в рабочее окружение прогона. ' +
      'Флаг `--reset` перед этим удаляет только QA-бюджеты и QA-цели пользователя.',
  );
  if (results) {
    line();
    line(
      '> В этом прогоне SQL-набор выполнен автоматически (этапы 00 → 01); отдельные статусы ' +
        'в таблице не проставляются, потому что SQL-проверки не входят в `result.json` newman.',
    );
  }
  line();

  // --- 5. API --------------------------------------------------------------
  line('## 5. Чек-лист API по коллекциям');
  line();
  for (const collection of collections) {
    const collectionRows = rows.filter((row) => row.prefix === collection.prefix);
    line(`### ${collection.prefix} — ${collection.title}`);
    line();
    if (collection.description) {
      line(`_${mdEscape(collection.description)}_`);
      line();
    }
    if (collection.dependsOn.length) {
      line(`**Зависит от коллекций:** ${collection.dependsOn.join(', ')}.`);
      line();
    }
    for (const row of collectionRows) {
      const codes = row.expectedCodes.length ? row.expectedCodes.join(' / ') : '—';
      const blocking = row.blocking ? ' **(блокирующая)**' : '';
      const result = resultOf(row, lookup);
      const checkbox = result ? (result.passed ? 'x' : ' ') : ' ';
      const outcome = result
        ? result.passed
          ? ' — ✅ PASS'
          : ` — ❌ FAIL (факт ${result.code ?? '—'})`
        : '';
      line(
        `- [${checkbox}] \`${row.id}\` **${mdEscape(row.step)}** — \`${row.method} ${mdEscape(row.endpoint)}\` ` +
          `→ ${codes}${blocking}${outcome}`,
      );
      if (row.prerequisites.length) {
        line(`  - предусловия: ${row.prerequisites.map(mdEscape).join('; ')}`);
      }
      if (row.dependsOn.length) {
        line(`  - зависит от: коллекции ${row.dependsOn.join(', ')}`);
      }
      if (row.sameCollectionDeps.length) {
        line(`  - внутри коллекции: сначала ${row.sameCollectionDeps.map(mdEscape).join('; ')}`);
      }
      if (row.writes.length) {
        line(`  - записывает в env: ${row.writes.map((variable) => `\`${variable}\``).join(', ')}`);
      }
      if (row.assertions.length) {
        line(`  - проверки: ${row.assertions.map((assertion) => `«${mdEscape(assertion)}»`).join('; ')}`);
      }
    }
    line();
  }

  // --- 6. CI ---------------------------------------------------------------
  line('## 6. Пайплайн CI');
  line();
  line(
    'Workflow `.github/workflows/postman-newman.yml` запускается на каждый `push` и `pull_request` ' +
      '(и вручную через `workflow_dispatch`).',
  );
  line();
  line('| Этап | Проверка | Ожидание | Артефакт | Статус |');
  line('|---|---|---|---|---|');
  for (const item of pipeline) {
    line(
      `| ${mdEscape(item.stage)} | ${mdEscape(item.check)} | ${mdEscape(item.expected)} | ` +
        `${mdEscape(item.artifact)} |  |`,
    );
  }
  if (results) {
    line();
    line(
      `> Прогон \`${runLabel}\` выполнен локально (\`npm run qa\`), а не через GitHub Actions, ` +
        'поэтому статусы CI-этапов не заполняются.',
    );
  }
  line();

  // --- 7. Переменные -------------------------------------------------------
  line('## 7. Переменные Postman Environment');
  line();
  line(
    'Переменные задаются в `FinanceApp_Local.postman_environment.json`; при автоматическом прогоне ' +
      'подставляются в рабочую копию окружения. Вручную заполнять нужно только те, что помечены «да».',
  );
  line();
  line('| Переменная | По умолчанию | Чем заполняется | Примечание | Ручной ввод |');
  line('|---|---|---|---|---|');
  for (const variable of variables) {
    line(
      `| \`${variable.key}\` | ${mdEscape(variable.defaultValue)} | ${mdEscape(variable.producer)} | ` +
        `${mdEscape(variable.note)} | ${variable.filledAutomatically ? 'нет' : 'да'} |`,
    );
  }
  line();

  // --- 8. Журнал прогона ---------------------------------------------------
  line('## 8. Журнал ручного прогона');
  line();
  line(
    results
      ? `Заполнено автоматически из прогона \`${runLabel}\`. Для ручной приёмки можно править статусы и ` +
          'комментарии; повторная генерация с `--results` перезапишет таблицу.'
      : 'Заполняется по результатам ручного прогона. Для автоматического прогона источник фактических ' +
          'результатов — `report.html` / `report.md` (раздел 10).',
  );
  line();
  line('| ID | Шаг | Ожидаемый код | Факт. код | Статус | Комментарий / дефект |');
  line('|---|---|---|---|---|---|');
  for (const row of rows) {
    const codes = row.expectedCodes.length ? row.expectedCodes.join(' / ') : '—';
    const result = resultOf(row, lookup);
    const actualCode = result && result.code !== null && result.code !== undefined ? String(result.code) : '';
    const status = result ? (result.passed ? 'PASS' : 'FAIL') : '';
    line(`| ${row.id} | ${mdEscape(row.step)} | ${codes} | ${actualCode} | ${status} | ${mdEscape(resultComment(result))} |`);
  }
  line();

  // --- 9. Дефекты ----------------------------------------------------------
  line('## 9. Журнал дефектов (шаблон)');
  line();
  line('| ID | ID шага | Коллекция | Запрос | Факт. код | Ожидалось | Описание | Severity | Статус | Ссылка |');
  line('|---|---|---|---|---|---|---|---|---|---|');
  line(
    '| `DEF-001` | `PM-08-02` | 08 — Sync | 02 — Неверный формат месяца | 500 | 400 | Пример: неверный месяц даёт 500 вместо 400 | Major | Открыт | — |',
  );
  line();
  line('Severity: `Blocker`, `Critical`, `Major`, `Minor`, `Trivial`.');
  line('Статус дефекта: `Открыт` → `В работе` → `Исправлен` → `Проверен` → `Закрыт`.');
  line();

  // --- 10. Артефакты прогона ----------------------------------------------
  line('## 10. Артефакты автоматического прогона');
  line();
  line('Каталог `postman/reports/<run>/` после `npm run qa`:');
  line();
  line('| Файл | Назначение |');
  line('|---|---|');
  line('| `report.html` | Подробный отчёт: сводка, коллекции, проверки, тела упавших запросов |');
  line('| `report.md` | Тот же отчёт в Markdown — для PR, чата и ревью |');
  line('| `summary.md` | Короткая сводка для `$GITHUB_STEP_SUMMARY` |');
  line('| `junit.xml` | JUnit для CI и трекинга тестов |');
  line('| `result.json` | Машиночитаемая модель отчёта |');
  line('| `raw/*.json` | Сырые экспорты newman по коллекциям |');
  line('| `junit/*.xml` | JUnit-экспорт newman по коллекциям |');
  line('| `manifest.json` | Порядок коллекций, коды выхода, длительности, commit |');
  line('| `environment.json` | Рабочее окружение прогона (содержит JWT и пароль — не публиковать) |');
  line();
  line(
    'В CI всё перечисленное, кроме `environment.json`, публикуется артефактом `postman-newman-report` ' +
      'и доступно в разделе Artifacts запуска.',
  );
  line();

  // --- 11. Критерии --------------------------------------------------------
  line('## 11. Критерии приёмки прогона');
  line();
  line('- Все коллекции выполнены в порядке номеров `00 → 16` без пропусков.');
  line('- Нет упавших проверок и запросов в `report.html` / `report.md` (кроме явно пропущенных).');
  line('- `junit.xml` не содержит `failure`/`error`; артефакт отчёта приложен к запуску CI.');
  line('- `connectionId`, `token`, `goalId`, `transactionId`, `budgetId` заполнены автоматически — руками не вводятся.');
  line('- При падении заведён дефект с ID шага и ссылкой на прогон.');
  line();
  line('---');
  line();
  line(
    `_Артефакт сгенерирован из \`${sourcePath}\`. Перегенерация: \`cd postman && npm run checklist\`._`,
  );
  line();

  return `${L.join('\n')}\n`;
}

export function writeChecklist({
  collections,
  outFile,
  environment,
  sourcePath,
  results,
  resultsPath,
  resultsRelative,
}) {
  const { rows, collections: collectionsMeta } = collectChecklist({ collections });
  const generatedAt = new Date().toISOString().replace('T', ' ').slice(0, 19);

  const markdown = renderChecklist({
    rows,
    collections: collectionsMeta,
    environment,
    generatedAt,
    sourcePath: sourcePath ?? 'postman/collections',
    results,
    resultsPath,
    resultsRelative,
  });

  mkdirSync(dirname(outFile), { recursive: true });
  writeFileSync(outFile, markdown, 'utf8');

  return {
    markdownFile: outFile,
    stats: {
      collections: collectionsMeta.length,
      requests: rows.length,
      assertions: rows.reduce((sum, row) => sum + row.assertions.length, 0),
    },
  };
}
