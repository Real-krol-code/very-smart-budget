#!/usr/bin/env node
/**
 * qa-run.mjs — автоматизация QA-прогона Postman-коллекций Finance App.
 *
 * Что делает:
 *   1) dataset  — готовит набор данных в PostgreSQL (SQL из postman/sql), включая
 *                 автоматическое получение connectionId из bank_connections
 *                 и invalidConnectionId для сценариев ошибок Same Bank;
 *   2) test     — запускает коллекции newman строго в порядке числовых префиксов
 *                 (00 → 23), передавая состояние между прогонами через
 *                 экспорт/импорт Postman Environment;
 *   3) report   — собирает self-contained HTML-отчёт, JUnit XML и Markdown-сводку.
 *
 * Команды:
 *   node scripts/qa-run.mjs ci         # локальный CI: .env + docker compose up --wait + run
 *   node scripts/qa-run.mjs run        # dataset + test + report (по умолчанию)
 *   node scripts/qa-run.mjs dataset    # только SQL-подготовка
 *   node scripts/qa-run.mjs test       # только newman + report (нужен готовый dataset)
 *   node scripts/qa-run.mjs report     # пересобрать отчёт по последним raw-результатам
 *   node scripts/qa-run.mjs list       # показать порядок запуска коллекций
 *   node scripts/qa-run.mjs checklist  # перегенерировать QA art/Postman_Checklist.md
 *
 * Примеры:
 *   npm run ci
 *   npm run qa
 *   npm run qa -- --reset --fail-fast
 *   npm run qa -- --no-dataset --connection-id 11111111-1111-4111-8111-111111111111
 *   npm run qa -- --only 00,01,02 --base-url http://localhost:8080
 *
 * Переменные окружения (все опциональны):
 *   QA_BASE_URL, QA_SAME_BANK_URL, QA_LOGIN, QA_PASSWORD,
 *   QA_SAME_BANK_TOKEN, QA_SAME_NOTIFICATION_URL, QA_SAME_NOTIFICATION_TOKEN,
 *   QA_EXTERNAL_USER_ID, QA_CONNECTION_ID,
 *   POSTGRES_DB, POSTGRES_USER, POSTGRES_PASSWORD, POSTGRES_HOST_PORT,
 *   GITHUB_SHA, GITHUB_REF_NAME, GITHUB_RUN_ID
 */

import { spawnSync } from 'node:child_process';
import { randomBytes } from 'node:crypto';
import {
  existsSync,
  mkdirSync,
  readFileSync,
  readdirSync,
  rmSync,
  writeFileSync,
} from 'node:fs';
import { createRequire } from 'node:module';
import { dirname, join, relative, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { buildReports } from './lib/newman-report.mjs';
import { writeChecklist } from './lib/checklist.mjs';
import { validateCollectionScripts } from './lib/collection-check.mjs';

const SCRIPT_DIR = dirname(fileURLToPath(import.meta.url));
const POSTMAN_DIR = resolve(SCRIPT_DIR, '..');
const ROOT_DIR = resolve(POSTMAN_DIR, '..');

const COLLECTIONS_DIR = join(POSTMAN_DIR, 'collections');
const SQL_DIR = join(POSTMAN_DIR, 'sql');
const DEFAULT_ENV_FILE = join(POSTMAN_DIR, 'FinanceApp_Local.postman_environment.json');
const REPORTS_DIR = join(POSTMAN_DIR, 'reports');

// ---------------------------------------------------------------------------
// CLI
// ---------------------------------------------------------------------------

const COMMANDS = ['run', 'ci', 'dataset', 'test', 'report', 'list', 'checklist', 'help'];

const USAGE = `
Использование: node scripts/qa-run.mjs <команда> [опции]

Команды:
  ci         локальное воспроизведение CI: .env + docker compose up --wait + run
  run        dataset + test + report (по умолчанию)
  dataset    только SQL-подготовка набора данных
  test       только прогон коллекций newman (dataset уже должен быть готов)
  report     пересобрать отчёт по существующим raw-результатам
  list       показать порядок запуска коллекций
  checklist  перегенерировать QA art/Postman_Checklist.md из коллекций

Опции:
  --out <dir>              каталог результатов (по умолчанию postman/reports/<время>)
  --env <file>             базовое Postman Environment (по умолчанию FinanceApp_Local...)
  --no-dataset             не выполнять SQL-подготовку
  --reset                  перед подготовкой удалить QA-бюджеты и QA-цели
  --dataset-only           алиас команды dataset
  --no-build               для команды ci: не пересобирать образы
  --reinit-db              для команды ci: удалить контейнеры и volume БД перед запуском
  --connection-id <uuid>   не искать connectionId в БД, использовать заданный
  --base-url <url>         переопределить baseUrl
  --same-bank-url <url>    переопределить sameBankBaseUrl
  --login <email>          переопределить login
  --password <pass>        переопределить password
  --same-bank-token <t>    переопределить sameBankToken
  --same-notification-url <url>    переопределить sameNotificationBaseUrl
  --same-notification-token <t>    переопределить sameNotificationToken
  --external-user-id <id>  внешний пользователь Same Bank (по умолчанию ext-user-1)
  --db-mode docker|host    как выполнять psql (по умолчанию docker)
  --db-service <name>      сервис PostgreSQL в compose (по умолчанию postgres)
  --compose-file <file>    compose-файл (по умолчанию docker-compose.yml)
  --psql <path>            путь к psql для --db-mode host
  --only 00,01,02          запустить только коллекции с указанными префиксами
  --skip 15,16             исключить коллекции с указанными префиксами
  --fail-fast              остановиться после первой упавшей коллекции
  --push-test              включить pushTestEnabled=true (коллекция 22; qa-run сам сбрасывает same-notification в run/ci)
  --scheduler-test         включить schedulerTestEnabled=true (коллекция 23; qa-run сам переключает SYNC_CRON на время коллекции)
  --newman <path>          путь к newman (bin/newman.js)
  --timeout-request <ms>   таймаут HTTP-запроса (по умолчанию 20000)
  --results <dir>          для checklist: заполнить чек-лист результатами прогона (result.json)
  --keep-out               не удалять предыдущий каталог результатов
  -h, --help               эта справка
`.trim();

function parseArgs(argv) {
  const args = { _: [] };
  const withValue = new Set([
    'out', 'env', 'connection-id', 'base-url', 'same-bank-url', 'login', 'password',
    'same-bank-token', 'same-notification-url', 'same-notification-token',
    'external-user-id', 'db-mode', 'db-service', 'compose-file',
    'psql', 'only', 'skip', 'newman', 'timeout-request', 'results',
  ]);
  const flags = new Set([
    'no-dataset', 'reset', 'dataset-only', 'fail-fast', 'keep-out', 'help', 'no-build', 'reinit-db',
    'push-test', 'scheduler-test',
  ]);

  for (let i = 0; i < argv.length; i += 1) {
    const token = argv[i];
    if (!token.startsWith('-')) {
      args._.push(token);
      continue;
    }
    const name = token.replace(/^--?/, '');
    if (name === 'h') {
      args.help = true;
      continue;
    }
    if (flags.has(name)) {
      args[name] = true;
      continue;
    }
    if (withValue.has(name)) {
      const value = argv[i + 1];
      if (value === undefined || value.startsWith('--')) {
        fail(`Опция --${name} требует значение`);
      }
      args[name] = value;
      i += 1;
      continue;
    }
    fail(`Неизвестная опция: ${token}`);
  }
  return args;
}

function fail(message) {
  console.error(`\n[qa-run] ОШИБКА: ${message}\n`);
  process.exit(2);
}

const log = {
  step: (msg) => console.log(`\n\x1b[1m==> ${msg}\x1b[0m`),
  info: (msg) => console.log(`    ${msg}`),
  warn: (msg) => console.log(`    \x1b[33m! ${msg}\x1b[0m`),
  error: (msg) => console.error(`    \x1b[31m× ${msg}\x1b[0m`),
  raw: (msg) => console.log(msg),
};

// ---------------------------------------------------------------------------
// .env / окружение
// ---------------------------------------------------------------------------

/** JSON/ENV, отредактированные в Блокноте, могут начинаться с BOM. */
function stripBom(text) {
  return String(text).replace(/^\uFEFF/, '');
}

function readDotEnv(file) {
  if (!existsSync(file)) return {};
  const result = {};
  for (const line of stripBom(readFileSync(file, 'utf8')).split(/\r?\n/)) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const eq = trimmed.indexOf('=');
    if (eq <= 0) continue;
    const key = trimmed.slice(0, eq).trim();
    let value = trimmed.slice(eq + 1).trim();
    if (
      (value.startsWith('"') && value.endsWith('"')) ||
      (value.startsWith("'") && value.endsWith("'"))
    ) {
      value = value.slice(1, -1);
    }
    result[key] = value;
  }
  return result;
}

function buildConfig(args) {
  const dotenv = readDotEnv(join(ROOT_DIR, '.env'));
  const pick = (...keys) => {
    for (const key of keys) {
      if (process.env[key] !== undefined && process.env[key] !== '') return process.env[key];
      if (dotenv[key] !== undefined && dotenv[key] !== '') return dotenv[key];
    }
    return undefined;
  };

  const explicitOut = args.out ? resolve(process.cwd(), args.out) : null;
  const stamp = new Date().toISOString().replace(/[:.]/g, '-').replace('T', '_').slice(0, 19);
  const outDir = explicitOut ?? join(REPORTS_DIR, `run-${stamp}`);

  const command = args['dataset-only'] ? 'dataset' : (args._[0] ?? 'run');

  const config = {
    command,
    outDir,
    envFile: args.env ? resolve(ROOT_DIR, args.env) : DEFAULT_ENV_FILE,
    // SQL-набор выполняется для полного прогона `run` и для локального CI (`ci`).
    // `test` работает с уже подготовленной БД.
    dataset: (command === 'run' || command === 'ci') && !args['no-dataset'],
    reset: Boolean(args.reset),
    build: !args['no-build'],
    reinitDb: Boolean(args['reinit-db']),
    results: args.results ? resolve(process.cwd(), args.results) : null,
    failFast: Boolean(args['fail-fast']),
    pushTest: Boolean(args['push-test']),
    schedulerTest: Boolean(args['scheduler-test']),
    keepOut: Boolean(args['keep-out']),
    only: args.only ? normalizePrefixList(args.only) : null,
    skip: args.skip ? normalizePrefixList(args.skip) : null,
    newmanPath: args.newman ?? process.env.NEWMAN_BIN ?? null,
    timeoutRequest: Number(args['timeout-request'] ?? 20000),
    overrides: {
      baseUrl: args['base-url'] ?? pick('QA_BASE_URL'),
      sameBankBaseUrl: args['same-bank-url'] ?? pick('QA_SAME_BANK_URL'),
      login: args.login ?? pick('QA_LOGIN') ?? pick('APP_BOOTSTRAP_USER_EMAIL'),
      password: args.password ?? pick('QA_PASSWORD') ?? pick('APP_BOOTSTRAP_USER_PASSWORD'),
      sameBankToken:
        args['same-bank-token'] ?? pick('QA_SAME_BANK_TOKEN') ?? pick('SAME_BANK_SERVICE_TOKEN'),
      sameBankClientId:
        args['same-bank-client-id'] ?? pick('QA_SAME_BANK_CLIENT_ID') ?? pick('SAME_BANK_CLIENT_ID') ?? 'finance-backend',
      sameNotificationBaseUrl:
        args['same-notification-url'] ?? pick('QA_SAME_NOTIFICATION_URL'),
      sameNotificationToken:
        args['same-notification-token'] ?? pick('QA_SAME_NOTIFICATION_TOKEN') ?? pick('APP_PUSH_TOKEN'),
      externalUserId: args['external-user-id'] ?? pick('QA_EXTERNAL_USER_ID') ?? 'ext-user-1',
      connectionId: args['connection-id'] ?? pick('QA_CONNECTION_ID'),
    },
    db: {
      mode: args['db-mode'] ?? 'docker',
      service: args['db-service'] ?? 'postgres',
      composeFile: args['compose-file'] ?? 'docker-compose.yml',
      psql: args.psql ?? 'psql',
      database: pick('POSTGRES_DB') ?? 'smart_budget',
      user: pick('POSTGRES_USER') ?? 'smart_budget',
      password: pick('POSTGRES_PASSWORD'),
      hostPort: pick('POSTGRES_HOST_PORT') ?? '5433',
      host: pick('POSTGRES_HOST') ?? 'localhost',
    },
    git: {
      branch: process.env.GITHUB_REF_NAME ?? process.env.GIT_BRANCH ?? readGit('rev-parse --abbrev-ref HEAD'),
      commit: (process.env.GITHUB_SHA ?? readGit('rev-parse --short HEAD') ?? '').slice(0, 12),
    },
    ci: {
      runId: process.env.GITHUB_RUN_ID ?? null,
      serverUrl: process.env.GITHUB_SERVER_URL ?? null,
      repository: process.env.GITHUB_REPOSITORY ?? null,
      workflow: process.env.GITHUB_WORKFLOW ?? null,
    },
  };

  return config;
}

function readGit(args) {
  const res = spawnSync('git', args.split(' '), {
    cwd: ROOT_DIR,
    encoding: 'utf8',
    stdio: ['ignore', 'pipe', 'ignore'],
  });
  if (res.status !== 0 || !res.stdout) return null;
  return res.stdout.trim() || null;
}

// ---------------------------------------------------------------------------
// Коллекции
// ---------------------------------------------------------------------------

// Номера коллекций — «00»…«16», но пользователь может передать «0» или «0 1 2»
// (PowerShell превращает список через запятую в числа). Приводим к одному виду.
function normalizePrefix(value) {
  const text = String(value).trim();
  return /^\d+$/.test(text) ? String(Number(text)) : text;
}

function normalizePrefixList(value) {
  return String(value)
    .split(/[\s,]+/)
    .map((item) => item.trim())
    .filter(Boolean)
    .map(normalizePrefix);
}

function discoverCollections(config) {
  if (!existsSync(COLLECTIONS_DIR)) fail(`Не найден каталог коллекций: ${COLLECTIONS_DIR}`);

  const files = readdirSync(COLLECTIONS_DIR)
    .filter((name) => name.endsWith('.postman_collection.json'))
    .sort();

  const collections = [];
  const seen = new Map();

  for (const file of files) {
    const match = /^(\d+)[_-]/.exec(file);
    if (!match) {
      log.warn(`Пропущен файл без числового префикса: ${file}`);
      continue;
    }
    const prefix = match[1];
    if (seen.has(prefix)) {
      fail(`Дублирующийся номер коллекции ${prefix}: ${seen.get(prefix)} и ${file}`);
    }
    seen.set(prefix, file);

    const fullPath = join(COLLECTIONS_DIR, file);
    let name = file;
    let itemCount = 0;
    try {
      const doc = JSON.parse(stripBom(readFileSync(fullPath, 'utf8')));
      name = doc.info?.name ?? file;
      itemCount = Array.isArray(doc.item) ? doc.item.length : 0;
    } catch (error) {
      fail(`Не удалось прочитать ${file}: ${error.message}`);
    }

    collections.push({ prefix, file, name, itemCount, path: fullPath });
  }

  collections.sort((a, b) => Number(a.prefix) - Number(b.prefix));

  // Предупреждаем о разрывах в нумерации: это почти всегда забытая коллекция.
  const expected = collections.map((c) => Number(c.prefix));
  for (let i = 1; i < expected.length; i += 1) {
    if (expected[i] !== expected[i - 1] + 1) {
      log.warn(
        `Разрыв в нумерации коллекций: ${expected[i - 1]} → ${expected[i]}. ` +
          'Порядок запуска определяется префиксом, проверьте, что коллекция не потеряна.',
      );
    }
  }

  let selected = collections;
  if (config.only) {
    const onlySet = new Set(config.only);
    const known = new Set(collections.map((c) => normalizePrefix(c.prefix)));
    const unknown = config.only.filter((p) => !known.has(p));
    if (unknown.length) fail(`Неизвестные номера в --only: ${unknown.join(', ')}`);
    selected = collections.filter((c) => onlySet.has(normalizePrefix(c.prefix)));
  }
  if (config.skip) {
    const skipSet = new Set(config.skip);
    selected = selected.filter((c) => !skipSet.has(normalizePrefix(c.prefix)));
  }
  if (selected.length === 0) fail('После применения --only/--skip не осталось коллекций');

  return { all: collections, selected };
}

// ---------------------------------------------------------------------------
// Postman Environment
// ---------------------------------------------------------------------------

function loadBaseEnvironment(config) {
  if (!existsSync(config.envFile)) fail(`Не найден Postman Environment: ${config.envFile}`);
  const doc = JSON.parse(stripBom(readFileSync(config.envFile, 'utf8')));
  if (!Array.isArray(doc.values)) fail(`Некорректный Postman Environment: ${config.envFile}`);
  return doc;
}

function setEnvValue(environment, key, value) {
  if (value === undefined || value === null || value === '') return;
  const entry = environment.values.find((item) => item.key === key);
  if (entry) {
    entry.value = String(value);
    entry.enabled = true;
  } else {
    environment.values.push({ key, value: String(value), type: 'default', enabled: true });
  }
}

function getEnvValue(environment, key) {
  return environment.values.find((item) => item.key === key)?.value ?? '';
}

function writeEnvironment(file, environment) {
  writeFileSync(file, `${JSON.stringify(environment, null, 2)}\n`, 'utf8');
}

// ---------------------------------------------------------------------------
// PostgreSQL
// ---------------------------------------------------------------------------

function psqlSpawn(config, extraArgs, input) {
  const { db } = config;
  let command;
  let args;
  let env = { ...process.env };

  if (db.mode === 'docker') {
    command = 'docker';
    args = [
      'compose',
      '-f', db.composeFile,
      'exec', '-T', db.service,
      'psql',
      '-U', db.user,
      '-d', db.database,
      ...extraArgs,
    ];
  } else if (db.mode === 'host') {
    command = db.psql;
    args = ['-U', db.user, '-d', db.database, ...extraArgs];
    env = {
      ...env,
      PGHOST: db.host,
      PGPORT: db.hostPort,
      PGDATABASE: db.database,
      PGUSER: db.user,
    };
    if (db.password) env.PGPASSWORD = db.password;
  } else {
    fail(`Неизвестный --db-mode: ${db.mode} (ожидается docker или host)`);
  }

  const result = spawnSync(command, args, {
    cwd: ROOT_DIR,
    env,
    input,
    encoding: 'utf8',
    maxBuffer: 32 * 1024 * 1024,
  });

  return result;
}

function psqlExplainFailure(result, config) {
  const executable = config.db.mode === 'docker' ? 'docker' : config.db.psql;

  if (result.error) {
    const code = result.error.code ?? 'ERROR';
    const hint =
      code === 'ENOENT'
        ? config.db.mode === 'docker'
          ? 'Docker не найден. Установите Docker Desktop / docker CLI или используйте --db-mode host.'
          : `Не найден ${executable}. Укажите --psql <путь> или используйте --db-mode docker.`
        : `Не удалось запустить ${executable} (${code}). Проверьте PATH и права.`;
    return `${hint} Детали: ${result.error.message}`;
  }

  const stderr = (result.stderr || '').trim();
  const stdout = (result.stdout || '').trim();
  const detail = [stderr, stdout].filter(Boolean).join('\n').split(/\r?\n/).slice(-25).join('\n');
  return detail || `команда psql завершилась без вывода, код выхода ${result.status}`;
}

function runSqlFile(config, fileName, params) {
  const file = join(SQL_DIR, fileName);
  if (!existsSync(file)) fail(`Не найден SQL-файл: ${file}`);

  const psqlVars = ['-v', 'ON_ERROR_STOP=1'];
  for (const [key, value] of Object.entries(params)) {
    psqlVars.push('-v', `${key}=${value}`);
  }

  log.info(`psql → ${fileName}`);
  const result = psqlSpawn(config, [...psqlVars, '-f', '-'], readFileSync(file));

  const output = `${result.stdout || ''}${result.stderr || ''}`.trim();
  if (output) log.raw(output);

  if (result.status !== 0) {
    fail(`SQL ${fileName} завершился с ошибкой: ${psqlExplainFailure(result, config)}`);
  }
}

function sqlLiteral(value) {
  return `'${String(value).replace(/'/g, "''")}'`;
}

function queryScalar(config, sql) {
  const args = ['-t', '-A', '-q', '-v', 'ON_ERROR_STOP=1', '-c', sql];

  const result = psqlSpawn(config, args);
  if (result.status !== 0) {
    fail(`SQL-запрос не выполнен: ${psqlExplainFailure(result, config)}`);
  }
  return (result.stdout || '').trim();
}

function prepareDataset(config, email) {
  const externalUserId = config.overrides.externalUserId;
  const params = { qa_email: email, external_user_id: externalUserId };

  if (config.db.mode === 'docker' && !existsSync(join(ROOT_DIR, '.env'))) {
    log.warn(
      'В корне репозитория нет .env — docker compose может не найти POSTGRES_*. ' +
        'Создайте .env по .env.example.',
    );
  }

  log.step('Набор данных PostgreSQL');
  log.info(`пользователь: ${email}`);
  log.info(`Same Bank external user: ${externalUserId}`);
  log.info(`режим БД: ${config.db.mode}${config.db.mode === 'docker' ? ` (сервис ${config.db.service}, ${config.db.composeFile})` : ` (${config.db.host}:${config.db.hostPort})`}`);

  if (config.reset) {
    runSqlFile(config, '02_reset_qa_data.sql', { qa_email: email });
  }

  runSqlFile(config, '00_prepare_dataset.sql', params);
  runSqlFile(config, '03_prepare_scenarios.sql', { qa_email: email });
  runSqlFile(config, '01_verify_dataset.sql', { qa_email: email });

  const connectionId = queryScalar(
    config,
    `SELECT bc.id
       FROM bank_connections bc
       JOIN users u ON u.id = bc.user_id
      WHERE lower(u.email) = lower(${sqlLiteral(email)})
        AND bc.provider_code = 'SAME_BANK'
        AND bc.external_account_id = ${sqlLiteral(externalUserId)}
      ORDER BY bc.created_at
      LIMIT 1;`,
  );

  if (!connectionId) {
    fail(
      'Не удалось получить connectionId из bank_connections. ' +
        'Проверьте, что SQL 00_prepare_dataset.sql выполнился без ошибок.',
    );
  }
  log.info(`connectionId: ${connectionId}`);

  const invalidConnectionId = queryScalar(
    config,
    `SELECT bc.id
       FROM bank_connections bc
       JOIN users u ON u.id = bc.user_id
      WHERE lower(u.email) = lower(${sqlLiteral(email)})
        AND bc.provider_code = 'SAME_BANK'
        AND bc.external_account_id = 'ext-user-invalid'
      ORDER BY bc.created_at
      LIMIT 1;`,
  );
  if (invalidConnectionId) {
    log.info(`invalidConnectionId: ${invalidConnectionId}`);
  } else {
    log.warn('invalidConnectionId не найден — сценарии 08 с частичной ошибкой будут пропущены');
  }

  return { connectionId, invalidConnectionId };
}

// ---------------------------------------------------------------------------
// Локальное воспроизведение CI
// ---------------------------------------------------------------------------

function validateLocalEnv(env) {
  const problems = [];
  const profiles = String(env.SPRING_PROFILES_ACTIVE ?? '')
    .split(',')
    .map((profile) => profile.trim())
    .filter(Boolean);

  if (env.APP_BOOTSTRAP_ENABLED !== 'true') {
    problems.push('APP_BOOTSTRAP_ENABLED должен быть true');
  }
  if (!profiles.includes('local')) {
    problems.push(
      'SPRING_PROFILES_ACTIVE=local обязателен (иначе bootstrap-пользователь не создаётся); см. .env.example',
    );
  }
  const secretBytes = Buffer.from(String(env.JWT_SECRET_BASE64 ?? ''), 'base64').length;
  if (secretBytes < 32) {
    problems.push(
      `JWT_SECRET_BASE64: после Base64-декодирования ${secretBytes} байт, нужно ≥ 32 (openssl rand -base64 32)`,
    );
  }
  const password = String(env.APP_BOOTSTRAP_USER_PASSWORD ?? '');
  if (password.length < 12 || Buffer.byteLength(password, 'utf8') > 72) {
    problems.push('APP_BOOTSTRAP_USER_PASSWORD: минимум 12 символов и не более 72 байт UTF-8');
  }
  for (const key of ['POSTGRES_DB', 'POSTGRES_USER', 'POSTGRES_PASSWORD', 'SAME_BANK_SERVICE_TOKEN']) {
    if (!env[key]) problems.push(`${key} не задан`);
  }
  return problems;
}

/**
 * Для `ci`: если .env нет — копирует .env.example и заменяет в копии только
 * JWT_SECRET_BASE64 на сгенерированный (32 случайных байта). Остальные значения
 * берутся из .env.example как есть. Существующий .env не изменяется, но
 * проверяются обязательные параметры.
 */
function ensureLocalEnv() {
  const envPath = join(ROOT_DIR, '.env');
  const examplePath = join(ROOT_DIR, '.env.example');
  log.step('Локальное окружение (.env)');

  if (!existsSync(envPath)) {
    if (!existsSync(examplePath)) {
      fail('Нет .env.example в корне репозитория — нечего копировать. Создайте .env вручную.');
    }

    const example = readFileSync(examplePath, 'utf8');
    const jwt = randomBytes(32).toString('base64');
    // Меняем только строку JWT: [ \t] вместо \s, чтобы не «съесть» пустую строку выше.
    const jwtLine = /^[ \t]*JWT_SECRET_BASE64[ \t]*=.*$/m;
    const content = jwtLine.test(example)
      ? example.replace(jwtLine, `JWT_SECRET_BASE64=${jwt}`)
      : `${example.replace(/\s*$/, '')}\nJWT_SECRET_BASE64=${jwt}\n`;

    writeFileSync(envPath, content, 'utf8');
    log.info('создан .env копированием .env.example');
    log.info('JWT_SECRET_BASE64: сгенерирован (32 случайных байта), остальные значения — из .env.example');
  } else {
    log.info('.env уже существует — используется как есть');
  }

  const env = readDotEnv(envPath);
  const problems = validateLocalEnv(env);
  if (problems.length) {
    fail(`Проверьте .env:\n    - ${problems.join('\n    - ')}`);
  }
  log.info(`логин Postman: ${env.APP_BOOTSTRAP_USER_EMAIL ?? '—'} (из .env)`);
  return env;
}

function composeArgs(config, rest) {
  const args = ['compose'];
  if (config.db.composeFile && config.db.composeFile !== 'docker-compose.yml') {
    args.push('-f', config.db.composeFile);
  }
  args.push(...rest);
  return args;
}

function runDocker(args, { capture = false, env } = {}) {
  return spawnSync('docker', args, {
    cwd: ROOT_DIR,
    stdio: capture ? ['ignore', 'pipe', 'pipe'] : 'inherit',
    encoding: capture ? 'utf8' : undefined,
    env: env ? { ...process.env, ...env } : process.env,
  });
}

function sqlIdentifier(value) {
  return `"${String(value).replace(/"/g, '""')}"`;
}

function lastLines(text, count = 5) {
  return String(text ?? '')
    .trim()
    .split(/\r?\n/)
    .slice(-count)
    .join(' ');
}

/**
 * Официальный образ PostgreSQL применяет POSTGRES_PASSWORD только при первой
 * инициализации volume. Если .env изменился, а volume остался старым, backend
 * падает с "password authentication failed for user". Здесь .env — источник
 * истины: проверяем пароль по TCP и при расхождении обновляем роль.
 */
function ensureDbPassword(config) {
  if (!config.db.password) {
    log.warn('POSTGRES_PASSWORD не задан в .env — проверка пароля пропущена');
    return;
  }

  // Подключение по TCP (host-аутентификация scram) — именно так ходит backend.
  // Пароль передаём в составе URI, чтобы не зависеть от поддержки `exec -e`.
  const uri =
    `postgresql://${encodeURIComponent(config.db.user)}:` +
    `${encodeURIComponent(config.db.password)}@127.0.0.1:5432/` +
    `${encodeURIComponent(config.db.database)}`;

  const checkArgs = ['exec', '-T', 'postgres', 'psql', uri, '-tAc', 'select 1'];

  const check = runDocker(composeArgs(config, checkArgs), { capture: true });
  if (check.status === 0 && (check.stdout ?? '').trim() === '1') {
    log.info('пароль PostgreSQL соответствует .env');
    return;
  }

  const checkOutput = `${check.stdout ?? ''}${check.stderr ?? ''}`;
  const passwordProblem = /password authentication failed|28P01/i.test(checkOutput);
  if (!passwordProblem) {
    fail(
      'Не удалось подключиться к PostgreSQL с параметрами из .env ' +
        `(user=${config.db.user}, db=${config.db.database}). ` +
        `Детали: ${lastLines(checkOutput)}`,
    );
  }

  log.warn(
    'Пароль PostgreSQL не совпадает с .env: volume БД создан раньше с другим паролем. ' +
      'Синхронизирую пароль роли с .env…',
  );

  const alter = runDocker(
    composeArgs(config, [
      'exec', '-T',
      'postgres', 'psql',
      '-U', config.db.user,
      '-d', config.db.database,
      '-v', 'ON_ERROR_STOP=1',
      '-c', `ALTER USER ${sqlIdentifier(config.db.user)} WITH PASSWORD ${sqlLiteral(config.db.password)};`,
    ]),
    { capture: true },
  );

  if (alter.status !== 0) {
    fail(
      'Не удалось обновить пароль роли PostgreSQL. ' +
        `Детали: ${lastLines(`${alter.stderr ?? ''}${alter.stdout ?? ''}`)}`,
    );
  }

  const recheck = runDocker(composeArgs(config, checkArgs), { capture: true });
  if (recheck.status !== 0) {
    fail(
      'Пароль PostgreSQL всё ещё не совпадает с .env. ' +
        'Проверьте POSTGRES_USER/POSTGRES_PASSWORD/POSTGRES_DB в .env либо пересоздайте локальную БД: ' +
        'npm run ci -- --reinit-db (удалит volume).',
    );
  }
  log.info('пароль роли PostgreSQL обновлён по .env');
}

function composeUp(config) {
  log.step('Docker Compose: запуск стека');

  const dockerInfo = spawnSync('docker', ['info'], { stdio: 'ignore' });
  if (dockerInfo.error || dockerInfo.status !== 0) {
    fail(
      'Docker недоступен. Запустите Docker Desktop (Linux engine) и проверьте `docker info`. ' +
        'Если Docker работает — проверьте права доступа к Docker API.',
    );
  }

  if (config.reinitDb) {
    log.warn('--reinit-db: удаляю контейнеры и volume PostgreSQL (локальные данные будут потеряны)');
    const down = runDocker(composeArgs(config, ['down', '-v', '--remove-orphans']));
    if (down.status !== 0) fail('Не удалось выполнить docker compose down -v');
  }

  log.info('запуск postgres');
  const postgres = runDocker(
    composeArgs(config, ['up', '-d', '--wait', '--wait-timeout', '180', 'postgres']),
  );
  if (postgres.error || postgres.status !== 0) {
    fail('PostgreSQL не запустился. Проверьте: docker compose logs postgres');
  }

  ensureDbPassword(config);

  log.info('запуск same-bank и backend');
  const rest = ['up', '-d'];
  if (config.build) rest.push('--build');
  rest.push('--wait', '--wait-timeout', '420', 'same-bank', 'backend');

  const result = runDocker(composeArgs(config, rest));
  if (result.error) {
    fail(
      `Docker недоступен (${result.error.code ?? result.error.message}). ` +
        'Запустите Docker Desktop и проверьте `docker info`.',
    );
  }
  if (result.status !== 0) {
    log.warn('логи backend (последние 80 строк):');
    runDocker(composeArgs(config, ['logs', '--no-color', '--tail=80', 'backend']));
    fail(
      'Стек не поднялся. Проверьте: docker compose ps; ' +
        'docker compose logs --tail=200 backend same-bank postgres. ' +
        'Если compose старый — обновите Docker Desktop (нужен флаг --wait).',
    );
  }
  log.info('стек healthy: postgres, same-bank, backend');
}

function composeServiceContainerId(config, service) {
  const result = runDocker(composeArgs(config, ['ps', '-q', service]), { capture: true });
  if (result.error || result.status !== 0) return null;
  return (result.stdout ?? '').trim().split(/\r?\n/)[0] || null;
}

function configureBackendSyncCron(config, cron) {
  log.info(`backend: SYNC_CRON=${cron}`);
  const result = runDocker(
    composeArgs(config, [
      'up', '-d', '--force-recreate', '--wait', '--wait-timeout', '180', 'backend',
    ]),
    { env: { SYNC_CRON: cron } },
  );
  if (result.error || result.status !== 0) {
    fail(
      `Не удалось пересоздать backend с SYNC_CRON=${cron}. ` +
        'Проверьте: docker compose logs --tail=100 backend',
    );
  }
}

function configuredSyncCron() {
  const dotenv = readDotEnv(join(ROOT_DIR, '.env'));
  return process.env.SYNC_CRON || dotenv.SYNC_CRON || '0 0 * * * *';
}

function resetPushTransport(config) {
  if (!composeServiceContainerId(config, 'same-notification')) {
    log.warn(
      'same-notification не найден среди контейнеров docker compose — ' +
        'сброс состояния /test/delivered пропущен',
    );
    return;
  }
  log.step('Docker Compose: сброс Same Notification Service');
  const result = runDocker(
    composeArgs(config, [
      'up', '-d', '--force-recreate', '--wait', '--wait-timeout', '180', 'same-notification',
    ]),
  );
  if (result.error || result.status !== 0) {
    fail(
      'Не удалось пересоздать same-notification. ' +
        'Проверьте: docker compose logs --tail=100 same-notification',
    );
  }
}

function resetSameBankState(config) {
  if (!composeServiceContainerId(config, 'same-bank')) {
    log.warn(
      'same-bank не найден среди контейнеров docker compose — ' +
        'сброс in-memory состояния Same Bank пропущен',
    );
    return;
  }
  log.step('Docker Compose: сброс in-memory состояния Same Bank');
  const result = runDocker(
    composeArgs(config, [
      'up', '-d', '--force-recreate', '--wait', '--wait-timeout', '180', 'same-bank',
    ]),
  );
  if (result.error || result.status !== 0) {
    fail(
      'Не удалось пересоздать same-bank. ' +
        'Проверьте: docker compose logs --tail=100 same-bank',
    );
  }
}

function shouldRunCollection(config, prefix) {
  const normalized = normalizePrefix(prefix);
  if (config.only && !config.only.includes(normalized)) return false;
  if (config.skip && config.skip.includes(normalized)) return false;
  return true;
}

// ---------------------------------------------------------------------------
// Newman
// ---------------------------------------------------------------------------

function resolveNewman(config) {
  if (config.newmanPath) {
    const explicit = resolve(ROOT_DIR, config.newmanPath);
    if (!existsSync(explicit)) fail(`Не найден newman по пути: ${explicit}`);
    return explicit.endsWith('.js') || explicit.endsWith('.mjs')
      ? { command: process.execPath, prefixArgs: [explicit] }
      : { command: explicit, prefixArgs: [] };
  }

  const require = createRequire(import.meta.url);
  try {
    const entry = require.resolve('newman/bin/newman.js', { paths: [POSTMAN_DIR] });
    return { command: process.execPath, prefixArgs: [entry] };
  } catch {
    // newman не установлен локально — продолжаем поиск.
  }

  const candidates =
    process.platform === 'win32'
      ? [
          join(process.env.APPDATA ?? '', 'npm', 'node_modules', 'newman', 'bin', 'newman.js'),
          join(process.env.ProgramFiles ?? '', 'nodejs', 'node_modules', 'newman', 'bin', 'newman.js'),
        ]
      : [
          '/usr/local/lib/node_modules/newman/bin/newman.js',
          '/usr/lib/node_modules/newman/bin/newman.js',
        ];

  for (const candidate of candidates) {
    if (candidate && existsSync(candidate)) {
      return { command: process.execPath, prefixArgs: [candidate] };
    }
  }

  fail(
    'newman не найден. Выполните `npm install` в каталоге postman/ ' +
      'или укажите путь: --newman <...>/node_modules/newman/bin/newman.js',
  );
}

function collectionTitle(collection) {
  return String(collection.name ?? '').replace(new RegExp(`^${collection.prefix}\\s*[—-]\\s*`), '');
}

function runNewmanCollection(config, newman, collection, envPath, rawDir, junitDir) {
  const baseName = collection.file.replace(/\.postman_collection\.json$/, '');
  const jsonExport = join(rawDir, `${baseName}.json`);
  const junitExport = join(junitDir, `${baseName}.xml`);

  const args = [
    'run', collection.path,
    '--environment', envPath,
    '--export-environment', envPath,
    '--reporters', 'cli,json,junit',
    '--reporter-json-export', jsonExport,
    '--reporter-junit-export', junitExport,
    '--timeout-request', String(config.timeoutRequest),
    '--timeout-script', '10000',
    '--color', 'off',
  ];

  log.step(`${collection.prefix} — ${collectionTitle(collection)}`);
  log.info(`${collection.itemCount} запрос(ов) · ${collection.file}`);

  const startedAt = Date.now();
  const result = spawnSync(newman.command, [...newman.prefixArgs, ...args], {
    cwd: ROOT_DIR,
    stdio: 'inherit',
    env: { ...process.env, FORCE_COLOR: '0' },
    timeout: 10 * 60 * 1000,
  });
  const durationMs = Date.now() - startedAt;

  const entry = {
    prefix: collection.prefix,
    file: collection.file,
    name: collection.name,
    itemCount: collection.itemCount,
    exitCode: result.status,
    signal: result.signal ?? null,
    timedOut: Boolean(result.error && result.error.code === 'ETIMEDOUT'),
    durationMs,
    jsonExport,
    junitExport,
  };

  if (result.error && result.error.code === 'ENOENT') {
    fail(`Не удалось запустить newman: ${result.error.message}`);
  }

  return entry;
}

function runCollections(config, environment, collections) {
  const newman = resolveNewman(config);
  const envPath = join(config.outDir, 'environment.json');

  const rawDir = join(config.outDir, 'raw');
  const junitDir = join(config.outDir, 'junit');
  mkdirSync(rawDir, { recursive: true });
  mkdirSync(junitDir, { recursive: true });

  writeEnvironment(envPath, environment);

  log.info(`newman: ${newman.prefixArgs[0] ?? newman.command}`);
  log.info(`окружение прогона: ${envPath}`);

  const runs = [];
  let stoppedEarly = false;
  const schedulerRequested =
    config.schedulerTest && collections.some((c) => normalizePrefix(c.prefix) === '23');
  let restoreSyncCron = null;

  try {
    for (const collection of collections) {
      if (stoppedEarly) {
        runs.push({
          prefix: collection.prefix,
          file: collection.file,
          name: collection.name,
          itemCount: collection.itemCount,
          skipped: true,
          exitCode: null,
          durationMs: 0,
        });
        continue;
      }

      if (
        schedulerRequested &&
        normalizePrefix(collection.prefix) === '23' &&
        restoreSyncCron === null
      ) {
        if (composeServiceContainerId(config, 'backend')) {
          restoreSyncCron = configuredSyncCron();
          log.step('Docker Compose: backend с быстрым cron для коллекции 23');
          configureBackendSyncCron(config, '*/10 * * * * *');
        } else {
          log.warn(
            'backend не найден среди контейнеров docker compose — ' +
              'предполагается, что SYNC_CRON=*/10 * * * * * уже задан',
          );
        }
      }

      const entry = runNewmanCollection(config, newman, collection, envPath, rawDir, junitDir);
      runs.push(entry);

      // Читаем актуальное окружение из файла, чтобы следующая коллекция получила
      // token/goalId/transactionId и т. д., записанные предыдущей.
      try {
        const refreshed = JSON.parse(stripBom(readFileSync(envPath, 'utf8')));
        if (Array.isArray(refreshed.values)) environment.values = refreshed.values;
      } catch (error) {
        log.warn(`Не удалось перечитать окружение после ${collection.prefix}: ${error.message}`);
      }

      const failed = entry.exitCode !== 0 || entry.timedOut;
      if (failed && config.failFast) {
        log.warn(`--fail-fast: остановка после коллекции ${collection.prefix}`);
        stoppedEarly = true;
      }
    }
  } finally {
    if (restoreSyncCron !== null) {
      log.step('Docker Compose: возврат backend к обычному cron');
      configureBackendSyncCron(config, restoreSyncCron);
    }
  }

  return { envPath, runs };
}

// ---------------------------------------------------------------------------
// Команды
// ---------------------------------------------------------------------------

function cmdList(config) {
  const { all } = discoverCollections(config);
  log.step('Порядок запуска коллекций');
  for (const collection of all) {
    log.info(`${collection.prefix}  ${collection.name}  (${collection.itemCount} запросов)`);
  }
  log.info(`Всего: ${all.length} коллекций, ${all.reduce((s, c) => s + c.itemCount, 0)} запросов`);
}

function cmdChecklist(config) {
  const { all } = discoverCollections(config);
  const outFile = join(ROOT_DIR, 'QA art', 'Postman_Checklist.md');

  let results = null;
  if (config.results) {
    const resultFile = join(config.results, 'result.json');
    if (!existsSync(resultFile)) {
      fail(`Не найден ${resultFile}. Укажите каталог прогона, где есть result.json.`);
    }
    results = JSON.parse(stripBom(readFileSync(resultFile, 'utf8')));
  }

  log.step('Генерация Markdown-чек-листа');
  const result = writeChecklist({
    collections: all,
    outFile,
    environment: loadBaseEnvironment(config),
    sourcePath: 'postman/collections',
    results,
    resultsPath: config.results,
    resultsRelative: config.results ? relative(POSTMAN_DIR, config.results) : null,
  });
  if (results) log.info(`заполнен результатами: ${config.results}`);
  log.info(`Артефакт: ${result.markdownFile}`);
  log.info(`Коллекций: ${result.stats.collections}, запросов: ${result.stats.requests}, проверок: ${result.stats.assertions}`);
}

function cmdDataset(config, baseEnv) {
  const login = config.overrides.login ?? getEnvValue(baseEnv, 'login');
  if (!login) {
    fail(
      'Не задан login: укажите APP_BOOTSTRAP_USER_EMAIL в .env, ' +
        'переменную QA_LOGIN или флаг --login',
    );
  }
  const dataset = prepareDataset(config, login);
  return { ...dataset, login };
}

function cmdTest(config, baseEnv, connectionId, invalidConnectionId) {
  const overrides = config.overrides;
  setEnvValue(baseEnv, 'baseUrl', overrides.baseUrl);
  setEnvValue(baseEnv, 'sameBankBaseUrl', overrides.sameBankBaseUrl);
  setEnvValue(baseEnv, 'sameNotificationBaseUrl', overrides.sameNotificationBaseUrl);
  setEnvValue(baseEnv, 'login', overrides.login);
  setEnvValue(baseEnv, 'password', overrides.password);
  setEnvValue(baseEnv, 'sameBankToken', overrides.sameBankToken);
  setEnvValue(baseEnv, 'sameBankClientId', overrides.sameBankClientId);
  setEnvValue(baseEnv, 'sameNotificationToken', overrides.sameNotificationToken);
  setEnvValue(baseEnv, 'externalUserId', overrides.externalUserId);
  setEnvValue(baseEnv, 'connectionId', connectionId ?? overrides.connectionId);
  setEnvValue(baseEnv, 'invalidConnectionId', invalidConnectionId);
  if (config.pushTest) setEnvValue(baseEnv, 'pushTestEnabled', 'true');
  if (config.schedulerTest) setEnvValue(baseEnv, 'schedulerTestEnabled', 'true');

  const resolvedConnectionId = getEnvValue(baseEnv, 'connectionId');
  if (resolvedConnectionId === 'PASTE_UUID_FROM_SQL' || !resolvedConnectionId) {
    fail(
      'connectionId не задан. Подготовьте dataset (команда run/dataset) ' +
        'или передайте --connection-id <uuid>.',
    );
  }

  const { all, selected } = discoverCollections(config);

  const scriptIssues = validateCollectionScripts(selected);
  if (scriptIssues.length) {
    fail(`Проблемы в скриптах коллекций:\n    - ${scriptIssues.join('\n    - ')}`);
  }

  log.step('Прогон newman');
  log.info(`коллекций к запуску: ${selected.length} из ${all.length}`);
  log.info(`baseUrl: ${getEnvValue(baseEnv, 'baseUrl')}`);
  log.info(`sameBankBaseUrl: ${getEnvValue(baseEnv, 'sameBankBaseUrl')}`);

  const { envPath, runs } = runCollections(config, baseEnv, selected);

  return { envPath, selected, all, baseEnv, runs };
}

function cmdReport(config) {
  const manifestPath = join(config.outDir, 'manifest.json');
  if (!existsSync(manifestPath)) {
    fail(`Не найден manifest.json в ${config.outDir}. Сначала выполните прогон (run/test).`);
  }
  const manifest = JSON.parse(stripBom(readFileSync(manifestPath, 'utf8')));
  const { summary } = buildReports({ outDir: config.outDir, manifest });
  log.step('Отчёт пересобран');
  log.info(`HTML:   ${join(config.outDir, 'report.html')}`);
  log.info(`JUnit:  ${join(config.outDir, 'junit.xml')}`);
  log.info(`Markdown: ${join(config.outDir, 'summary.md')}`);
  return { summary, failed: summary.status === 'FAIL' };
}

function main() {
  const args = parseArgs(process.argv.slice(2));
  if (args.help || args._[0] === 'help') {
    console.log(USAGE);
    return;
  }
  const config = buildConfig(args);
  if (!COMMANDS.includes(config.command)) {
    fail(`Неизвестная команда: ${config.command}. Доступно: ${COMMANDS.join(', ')}`);
  }

  if (config.command === 'list') {
    cmdList(config);
    return;
  }
  if (config.command === 'checklist') {
    cmdChecklist(config);
    return;
  }

  log.step('QA-прогон Postman');
  log.info(`корень: ${ROOT_DIR}`);
  log.info(`результаты: ${config.outDir}`);
  log.info(`ветка/commit: ${config.git.branch ?? '—'} / ${config.git.commit ?? '—'}`);

  mkdirSync(config.outDir, { recursive: true });
  if (!config.keepOut && config.command !== 'report') {
    // Чистим только артефакты прошлого прогона в том же каталоге.
    for (const name of ['raw', 'junit']) {
      rmSync(join(config.outDir, name), { recursive: true, force: true });
    }
  }

  const startedAt = new Date().toISOString();
  let connectionId = config.overrides.connectionId ?? null;
  let invalidConnectionId = null;
  let testResult = null;

  // Локальное воспроизведение CI: подготовить .env и поднять стек теми же
  // командами, что и workflow, затем выполнить обычный прогон.
  if (config.command === 'ci') {
    const localEnv = ensureLocalEnv();
    // buildConfig прочитал .env до его возможного создания — добираем значения.
    config.db.database = localEnv.POSTGRES_DB || config.db.database;
    config.db.user = localEnv.POSTGRES_USER || config.db.user;
    config.db.password = localEnv.POSTGRES_PASSWORD || config.db.password;
    config.overrides.login = config.overrides.login || localEnv.APP_BOOTSTRAP_USER_EMAIL;
    config.overrides.password = config.overrides.password || localEnv.APP_BOOTSTRAP_USER_PASSWORD;
    config.overrides.sameBankToken = config.overrides.sameBankToken || localEnv.SAME_BANK_SERVICE_TOKEN;
    config.overrides.sameNotificationToken = config.overrides.sameNotificationToken || localEnv.APP_PUSH_TOKEN;

    composeUp(config);
    config.reset = true; // повторяемость на локальной БД: сброс бюджета месяца и QA-целей
    log.info('стек запущен; по завершении остановите: docker compose down');
  }

  const baseEnv = loadBaseEnvironment(config);

  // Same Bank хранит демо-операции и QA-upsert'ы в памяти. Без пересоздания
  // контейнера между прогонами накопленные клиентские операции подменяют
  // исходные 120 демо-операций, и счётчики/пагинация становятся зависимыми
  // от предыдущего запуска. Полный run/ci всегда стартует с чистого банка.
  if (config.command === 'run' || config.command === 'ci') {
    resetSameBankState(config);
  }

  if (
    config.pushTest &&
    (config.command === 'run' || config.command === 'ci' || config.command === 'dataset') &&
    shouldRunCollection(config, '22')
  ) {
    resetPushTransport(config);
  }
  if (config.pushTest && config.command === 'test') {
    log.warn(
      '--push-test с командой test: состояние same-notification не сбрасывается; ' +
        'для чистого /test/delivered используйте run или ci',
    );
  }

  if (config.command === 'dataset') {
    cmdDataset(config, baseEnv);
    log.step('Готово');
    log.info('Набор данных подготовлен. Дальше: node scripts/qa-run.mjs test');
    return;
  }

  if (config.command === 'report') {
    const result = cmdReport(config);
    process.exitCode = result.failed ? 1 : 0;
    return;
  }

  if (config.dataset) {
    const dataset = cmdDataset(config, baseEnv);
    connectionId = dataset.connectionId;
    invalidConnectionId = dataset.invalidConnectionId;
  } else {
    log.step('Набор данных PostgreSQL');
    const reason = config.command === 'test' ? 'команда test' : '--no-dataset';
    log.info(`пропущен (${reason}), используем переданный connectionId`);
  }

  testResult = cmdTest(config, baseEnv, connectionId, invalidConnectionId);

  const manifest = {
    schemaVersion: 1,
    startedAt,
    finishedAt: new Date().toISOString(),
    environmentName: testResult.baseEnv.name,
    baseUrl: getEnvValue(testResult.baseEnv, 'baseUrl'),
    sameBankBaseUrl: getEnvValue(testResult.baseEnv, 'sameBankBaseUrl'),
    login: getEnvValue(testResult.baseEnv, 'login'),
    git: config.git,
    ci: config.ci,
    dataset: {
      prepared: Boolean(config.dataset),
      connectionId: getEnvValue(testResult.baseEnv, 'connectionId'),
      invalidConnectionId: getEnvValue(testResult.baseEnv, 'invalidConnectionId'),
    },
    collections: testResult.all.map((collection) => {
      const run = testResult.runs.find((item) => item.prefix === collection.prefix);
      return (
        run ?? {
          prefix: collection.prefix,
          file: collection.file,
          name: collection.name,
          itemCount: collection.itemCount,
          skipped: true,
          skippedByFilter: true,
          exitCode: null,
          durationMs: 0,
        }
      );
    }),
  };
  writeFileSync(join(config.outDir, 'manifest.json'), `${JSON.stringify(manifest, null, 2)}\n`, 'utf8');

  const { summary } = buildReports({ outDir: config.outDir, manifest });

  log.step('Итог');
  log.info(`коллекций: ${summary.totals.collections}, запросов: ${summary.totals.requests}, проверок: ${summary.totals.assertions}`);
  log.info(`упало проверок: ${summary.totals.failedAssertions}, упало запросов: ${summary.totals.failedRequests}`);
  log.info(`HTML:     ${join(config.outDir, 'report.html')}`);
  log.info(`JUnit:    ${join(config.outDir, 'junit.xml')}`);
  log.info(`Сводка:   ${join(config.outDir, 'summary.md')}`);

  const failed = summary.status === 'FAIL';
  if (failed) {
    log.error('Есть упавшие проверки — см. отчёт');
    process.exitCode = 1;
  } else {
    log.info('Все проверки прошли');
    process.exitCode = 0;
  }
}

main();
