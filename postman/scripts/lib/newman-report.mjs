/**
 * newman-report.mjs — агрегация результатов newman и генерация отчётов.
 *
 * На вход: manifest.json прогона + JSON-экспорты newman (по одному на коллекцию).
 * На выход:
 *   report.html  — self-contained отчёт (без внешних ассетов);
 *   junit.xml    — агрегированный JUnit XML для CI;
 *   summary.md   — краткая сводка для $GITHUB_STEP_SUMMARY и PR.
 */

import { existsSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

// ---------------------------------------------------------------------------
// Разбор результатов
// ---------------------------------------------------------------------------

function readJson(file) {
  try {
    return JSON.parse(readFileSync(file, 'utf8'));
  } catch {
    return null;
  }
}

function numeric(value, fallback = 0) {
  return Number.isFinite(value) ? value : fallback;
}

/**
 * newman в JSON-экспорте отдаёт URL не строкой, а объектом
 * { protocol, host: [...], port, path: [...], query: [...] }.
 */
function urlToString(url) {
  if (!url) return '';
  if (typeof url === 'string') return url;
  if (url.raw) return url.raw;

  const host = Array.isArray(url.host) ? url.host.join('.') : (url.host ?? '');
  const port = url.port ? `:${url.port}` : '';
  const path = Array.isArray(url.path) ? `/${url.path.join('/')}` : url.path ? `/${url.path}` : '';
  const query = Array.isArray(url.query)
    ? url.query
        .filter((param) => param && param.key)
        .map((param) => `${param.key}=${param.value ?? ''}`)
        .join('&')
    : '';
  return `${url.protocol ? `${url.protocol}://` : ''}${host}${port}${path}${query ? `?${query}` : ''}`;
}

/** Тело ответа в JSON-экспорте — Buffer в виде массива байтов. */
function responseBodyOf(response) {
  if (!response) return null;
  if (typeof response.body === 'string') return response.body;
  const data = response.stream?.data;
  if (Array.isArray(data)) {
    try {
      return Buffer.from(data).toString('utf8');
    } catch {
      return null;
    }
  }
  return null;
}

function requestBodyOf(request) {
  if (!request?.body) return null;
  if (typeof request.body.raw === 'string') return request.body.raw;
  if (Array.isArray(request.body.urlencoded)) {
    return request.body.urlencoded.map((entry) => `${entry.key}=${entry.value}`).join('&');
  }
  return null;
}

function parseCollectionRun(manifestEntry, outDir) {
  const base = {
    prefix: manifestEntry.prefix,
    name: manifestEntry.name,
    title: String(manifestEntry.name ?? '').replace(
      new RegExp(`^${manifestEntry.prefix}\\s*[—-]\\s*`),
      '',
    ),
    file: manifestEntry.file,
    exitCode: manifestEntry.exitCode,
    timedOut: Boolean(manifestEntry.timedOut),
    skipped: Boolean(manifestEntry.skipped),
    skippedByFilter: Boolean(manifestEntry.skippedByFilter),
    durationMs: numeric(manifestEntry.durationMs),
    requests: [],
    counts: { requests: 0, failedRequests: 0, assertions: 0, failedAssertions: 0, errors: 0 },
  };

  if (base.skipped) {
    base.status = 'SKIP';
    base.skipReason = base.skippedByFilter ? 'исключена фильтром --only/--skip' : 'не запускалась';
    return base;
  }

  const jsonPath = manifestEntry.jsonExport ?? join(outDir, 'raw', manifestEntry.file.replace(/\.postman_collection\.json$/, '.json'));
  const doc = existsSync(jsonPath) ? readJson(jsonPath) : null;

  if (!doc || !doc.run) {
    base.status = 'ERROR';
    base.error = base.timedOut
      ? 'newman не завершился за отведённое время'
      : `нет JSON-отчёта newman (exit code ${base.exitCode})`;
    base.counts.errors = 1;
    return base;
  }

  const run = doc.run;
  const rawExecutions = Array.isArray(run.executions) ? run.executions : [];

  // newman иногда дублирует запись выполнения (например, из-за pm.sendRequest):
  // у дубля тот же id и та же позиция курсора. Считаем такое выполнение один раз.
  const executions = [];
  const seenExecutions = new Set();
  for (const exec of rawExecutions) {
    const iteration = exec.cursor?.iteration ?? 0;
    const key = `${iteration}:${exec.id ?? exec.cursor?.position ?? executions.length}`;
    if (seenExecutions.has(key)) continue;
    seenExecutions.add(key);
    executions.push(exec);
  }
  const failures = Array.isArray(run.failures) ? run.failures : [];

  // newman кладёт ошибки в run.failures с полями { at, source.name, error }.
  const failuresByItem = new Map();
  for (const failure of failures) {
    const itemName = failure.source?.name ?? failure.at ?? '';
    if (!failuresByItem.has(itemName)) failuresByItem.set(itemName, []);
    failuresByItem.get(itemName).push(failure);
  }

  for (const exec of executions) {
    const name = exec.item?.name ?? '(без имени)';
    const itemFailures = failuresByItem.get(name) ?? [];

    const assertions = (exec.assertions ?? []).map((assertion) => ({
      name: assertion.assertion ?? '(без названия)',
      ok: !assertion.error,
      error: assertion.error?.message ?? null,
    }));

    const errorMessages = new Set();
    for (const failure of itemFailures) {
      const at = String(failure.at ?? '');
      if (at === 'request' || at === 'test-script' || at === 'prerequest') {
        errorMessages.add(failure.error?.message ?? `${at}: неизвестная ошибка`);
      }
    }
    if (exec.requestError && errorMessages.size === 0) {
      const { code, address, port } = exec.requestError;
      errorMessages.add(`${code ?? 'request error'}${address ? ` ${address}:${port ?? ''}` : ''}`);
    }
    if (exec.testScript?.error?.message) {
      errorMessages.add(`test-script: ${exec.testScript.error.message}`);
    }
    if (exec.prerequestScript?.error?.message) {
      errorMessages.add(`prerequest: ${exec.prerequestScript.error.message}`);
    }

    const response = exec.response;
    const request = exec.request ?? {};
    const requestErrors = [...errorMessages];

    const row = {
      name,
      method: request.method ?? '',
      url: urlToString(request.url),
      code: response ? numeric(response.code) : null,
      statusText: response?.status ?? (requestErrors.length ? 'request error' : ''),
      timeMs: response ? numeric(response.responseTime) : null,
      sizeBytes: response ? numeric(response.responseSize) : null,
      errors: requestErrors,
      assertions,
      requestBody: requestBodyOf(request),
      responseBody: responseBodyOf(response),
      passed: requestErrors.length === 0 && assertions.every((a) => a.ok),
    };

    base.requests.push(row);
    base.counts.requests += 1;
    base.counts.assertions += assertions.length;
    base.counts.failedAssertions += assertions.filter((a) => !a.ok).length;
    base.counts.errors += requestErrors.length;
    if (!row.passed) base.counts.failedRequests += 1;
  }

  const statsRequests = run.stats?.requests;
  if (base.counts.requests === 0 && statsRequests) {
    base.counts.requests = numeric(statsRequests.total);
  }

  // exit code newman — независимый признак падения (например, упавший test-script).
  const abnormalExit = base.exitCode !== null && base.exitCode !== undefined && base.exitCode !== 0;

  base.status =
    base.counts.failedAssertions > 0 ||
    base.counts.failedRequests > 0 ||
    base.counts.errors > 0 ||
    abnormalExit
      ? 'FAIL'
      : 'PASS';

  return base;
}

export function buildModel({ outDir, manifest }) {
  const collections = (manifest.collections ?? []).map((entry) => parseCollectionRun(entry, outDir));

  const totals = {
    collections: collections.filter((c) => c.status !== 'SKIP').length,
    skippedCollections: collections.filter((c) => c.status === 'SKIP').length,
    requests: 0,
    failedRequests: 0,
    assertions: 0,
    failedAssertions: 0,
    errors: 0,
    durationMs: 0,
  };

  for (const collection of collections) {
    totals.requests += collection.counts.requests;
    totals.failedRequests += collection.counts.failedRequests;
    totals.assertions += collection.counts.assertions;
    totals.failedAssertions += collection.counts.failedAssertions;
    totals.errors += collection.counts.errors;
    totals.durationMs += collection.durationMs;
  }

  const failedCollections = collections.filter((c) => c.status === 'FAIL' || c.status === 'ERROR');
  const status = failedCollections.length > 0 ? 'FAIL' : 'PASS';

  return {
    generatedAt: new Date().toISOString(),
    status,
    environmentName: manifest.environmentName ?? '—',
    baseUrl: manifest.baseUrl ?? '—',
    sameBankBaseUrl: manifest.sameBankBaseUrl ?? '—',
    login: manifest.login ?? '—',
    git: manifest.git ?? {},
    ci: manifest.ci ?? {},
    dataset: manifest.dataset ?? {},
    startedAt: manifest.startedAt,
    finishedAt: manifest.finishedAt,
    totals,
    collections,
    failedCollections: failedCollections.map((c) => ({ prefix: c.prefix, name: c.name, status: c.status })),
  };
}

// ---------------------------------------------------------------------------
// Утилиты форматирования
// ---------------------------------------------------------------------------

const escapeHtml = (value) =>
  String(value ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');

const escapeXml = (value) =>
  String(value ?? '')
    // eslint-disable-next-line no-control-regex
    .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/g, '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;');

function formatDuration(ms) {
  if (!ms || ms < 1000) return `${Math.round(ms ?? 0)} мс`;
  const seconds = ms / 1000;
  if (seconds < 60) return `${seconds.toFixed(1)} с`;
  const minutes = Math.floor(seconds / 60);
  const rest = Math.round(seconds % 60);
  return `${minutes} мин ${rest} с`;
}

function formatDate(iso) {
  if (!iso) return '—';
  const date = new Date(iso);
  if (Number.isNaN(date.getTime())) return '—';
  const pad = (n) => String(n).padStart(2, '0');
  return `${pad(date.getUTCDate())}.${pad(date.getUTCMonth() + 1)}.${date.getUTCFullYear()} ${pad(date.getUTCHours())}:${pad(date.getUTCMinutes())}:${pad(date.getUTCSeconds())} UTC`;
}

function truncate(value, limit) {
  const text = String(value ?? '');
  return text.length > limit ? `${text.slice(0, limit)}\n… (обрезано, всего ${text.length} символов)` : text;
}

const STATUS_LABEL = { PASS: 'PASS', FAIL: 'FAIL', ERROR: 'ERROR', SKIP: 'SKIP' };

// ---------------------------------------------------------------------------
// HTML
// ---------------------------------------------------------------------------

const CSS = `
:root {
  --bg: #f6f7f9; --card: #ffffff; --ink: #16181d; --muted: #6b7280;
  --line: #e5e7eb; --pass: #15803d; --pass-bg: #dcfce7; --fail: #b91c1c;
  --fail-bg: #fee2e2; --error: #b45309; --error-bg: #fef3c7; --skip: #4b5563;
  --skip-bg: #e5e7eb; --accent: #1d4ed8;
}
* { box-sizing: border-box; }
html { -webkit-text-size-adjust: 100%; }
body {
  margin: 0; background: var(--bg); color: var(--ink);
  font: 14px/1.5 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Arial, sans-serif;
}
.wrap { max-width: 1280px; margin: 0 auto; padding: 28px 20px 64px; }
header.hero { display: flex; flex-wrap: wrap; gap: 16px; align-items: flex-start; justify-content: space-between; }
h1 { margin: 0 0 4px; font-size: 24px; letter-spacing: -0.02em; }
.sub { color: var(--muted); font-size: 13px; }
.badge {
  display: inline-flex; align-items: center; gap: 8px; padding: 8px 14px; border-radius: 999px;
  font-weight: 700; font-size: 14px; letter-spacing: .04em; white-space: nowrap;
}
.badge.PASS { background: var(--pass-bg); color: var(--pass); }
.badge.FAIL { background: var(--fail-bg); color: var(--fail); }
.badge.ERROR { background: var(--error-bg); color: var(--error); }
.badge.SKIP { background: var(--skip-bg); color: var(--skip); }
.meta { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 12px; margin: 22px 0 0; }
.meta div { background: var(--card); border: 1px solid var(--line); border-radius: 10px; padding: 10px 14px; }
.meta dt { font-size: 11px; text-transform: uppercase; letter-spacing: .06em; color: var(--muted); margin: 0 0 2px; }
.meta dd { margin: 0; font-size: 13px; word-break: break-all; }
.tiles { display: grid; grid-template-columns: repeat(auto-fit, minmax(150px, 1fr)); gap: 12px; margin: 22px 0; }
.tile { background: var(--card); border: 1px solid var(--line); border-radius: 12px; padding: 14px 16px; }
.tile .v { font-size: 26px; font-weight: 700; letter-spacing: -0.03em; }
.tile .k { font-size: 12px; color: var(--muted); }
.tile.bad .v { color: var(--fail); }
.tile.good .v { color: var(--pass); }
.toolbar {
  display: flex; flex-wrap: wrap; gap: 10px; align-items: center; margin: 8px 0 18px;
  position: sticky; top: 0; z-index: 5; background: var(--bg); padding: 10px 0;
}
.toolbar input[type="search"] {
  flex: 1 1 260px; min-width: 200px; padding: 9px 12px; border: 1px solid var(--line);
  border-radius: 9px; font-size: 13px; background: var(--card); color: var(--ink);
}
.toolbar label { display: inline-flex; gap: 7px; align-items: center; font-size: 13px; color: var(--muted); cursor: pointer; }
.toolbar button {
  padding: 8px 12px; border: 1px solid var(--line); background: var(--card);
  border-radius: 9px; font-size: 13px; cursor: pointer; color: var(--ink);
}
.toolbar button:hover { border-color: #c7ccd6; }
section.coll { background: var(--card); border: 1px solid var(--line); border-radius: 14px; margin: 0 0 18px; overflow: hidden; }
.coll-head { display: flex; flex-wrap: wrap; gap: 10px 16px; align-items: center; padding: 14px 18px; border-bottom: 1px solid var(--line); }
.coll-num { font-variant-numeric: tabular-nums; font-weight: 700; color: var(--muted); font-size: 13px; min-width: 22px; }
.coll-name { font-weight: 650; font-size: 15px; flex: 1 1 auto; }
.coll-stats { color: var(--muted); font-size: 12px; font-variant-numeric: tabular-nums; }
.pill { font-size: 11px; font-weight: 700; padding: 3px 9px; border-radius: 999px; letter-spacing: .04em; }
.pill.PASS { background: var(--pass-bg); color: var(--pass); }
.pill.FAIL { background: var(--fail-bg); color: var(--fail); }
.pill.ERROR { background: var(--error-bg); color: var(--error); }
.pill.SKIP { background: var(--skip-bg); color: var(--skip); }
table { width: 100%; border-collapse: collapse; }
th, td { text-align: left; padding: 10px 14px; border-bottom: 1px solid var(--line); vertical-align: top; }
th { font-size: 11px; text-transform: uppercase; letter-spacing: .06em; color: var(--muted); background: #fafbfc; font-weight: 600; }
tr:last-child td { border-bottom: none; }
tr.row.fail { background: #fff7f7; }
.req { font-weight: 600; }
.ep { color: var(--muted); font-size: 12px; word-break: break-all; font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; }
.method { font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace; font-size: 11px; font-weight: 700; color: var(--accent); }
.code { font-variant-numeric: tabular-nums; font-weight: 700; font-size: 13px; }
.code.ok { color: var(--pass); }
.code.bad { color: var(--fail); }
.time { color: var(--muted); font-variant-numeric: tabular-nums; font-size: 12px; white-space: nowrap; }
.chips { display: flex; flex-wrap: wrap; gap: 4px; }
.chip { display: inline-block; font-size: 11px; padding: 2px 7px; border-radius: 6px; border: 1px solid transparent; }
.chip.ok { background: #f0fdf4; border-color: #bbf7d0; color: #166534; }
.chip.bad { background: #fef2f2; border-color: #fecaca; color: #991b1b; }
details { margin-top: 6px; }
details summary { cursor: pointer; color: var(--accent); font-size: 12px; }
pre {
  margin: 8px 0 0; padding: 10px 12px; background: #0f172a; color: #e2e8f0;
  border-radius: 8px; font-size: 11.5px; line-height: 1.45; overflow: auto; max-height: 340px;
  white-space: pre-wrap; word-break: break-word;
}
.err { color: var(--fail); font-size: 12px; margin: 4px 0 0; }
.empty { padding: 26px 18px; color: var(--muted); text-align: center; }
.note { margin: 26px 0 0; color: var(--muted); font-size: 12px; }
.note code { background: #eceef2; padding: 1px 5px; border-radius: 4px; }
[hidden] { display: none !important; }
@media (max-width: 720px) {
  th:nth-child(4), td:nth-child(4), th:nth-child(5), td:nth-child(5) { display: none; }
}
`;

const JS = `
(function () {
  var search = document.getElementById('q');
  var failedOnly = document.getElementById('only-failed');
  var rows = Array.prototype.slice.call(document.querySelectorAll('tr.row'));
  var sections = Array.prototype.slice.call(document.querySelectorAll('section.coll'));
  var counter = document.getElementById('visible');
  function apply() {
    var term = (search.value || '').trim().toLowerCase();
    var onlyFailed = failedOnly.checked;
    var shown = 0;
    rows.forEach(function (row) {
      var text = (row.dataset.search || '');
      var fail = row.dataset.status !== 'pass';
      var match = (!term || text.indexOf(term) !== -1) && (!onlyFailed || fail);
      row.hidden = !match;
      if (match) shown += 1;
    });
    sections.forEach(function (section) {
      var visible = section.querySelectorAll('tr.row:not([hidden])').length;
      section.hidden = visible === 0;
      var head = section.querySelector('.coll-stats');
      if (head) head.dataset.visible = String(visible);
    });
    if (counter) counter.textContent = String(shown);
  }
  if (search) search.addEventListener('input', apply);
  if (failedOnly) failedOnly.addEventListener('change', apply);
  document.querySelectorAll('[data-expand]').forEach(function (btn) {
    btn.addEventListener('click', function () {
      document.querySelectorAll('details').forEach(function (d) { d.open = true; });
    });
  });
  document.querySelectorAll('[data-collapse]').forEach(function (btn) {
    btn.addEventListener('click', function () {
      document.querySelectorAll('details').forEach(function (d) { d.open = false; });
    });
  });
  apply();
})();
`;

function renderRow(row, index) {
  const failed = !row.passed;
  const codeClass = row.code === null ? 'bad' : row.code >= 400 ? 'bad' : 'ok';
  const chips = row.assertions.length
    ? `<div class="chips">${row.assertions
        .map((a) => `<span class="chip ${a.ok ? 'ok' : 'bad'}" title="${escapeHtml(a.error ?? a.name)}">${a.ok ? '✓' : '✗'} ${escapeHtml(a.name)}</span>`)
        .join('')}</div>`
    : '<span class="time">нет проверок</span>';

  const details = [];
  if (row.errors.length) {
    details.push(`<div class="err">${row.errors.map((e) => escapeHtml(e)).join('<br>')}</div>`);
  }
  if (failed && row.assertions.some((a) => !a.ok)) {
    const failedAssertions = row.assertions.filter((a) => !a.ok);
    details.push(
      `<details><summary>Почему упало (${failedAssertions.length})</summary><pre>${escapeHtml(
        failedAssertions.map((a) => `✗ ${a.name}${a.error ? `\n  ${a.error}` : ''}`).join('\n\n'),
      )}</pre></details>`,
    );
  }
  if (failed && (row.requestBody || row.responseBody)) {
    details.push(
      `<details><summary>Тело запроса/ответа</summary>${
        row.requestBody ? `<pre>REQUEST\n${escapeHtml(truncate(row.requestBody, 4000))}</pre>` : ''
      }${row.responseBody ? `<pre>RESPONSE\n${escapeHtml(truncate(row.responseBody, 4000))}</pre>` : ''}</details>`,
    );
  }

  const search = `${row.name} ${row.method} ${row.url} ${row.statusText} ${row.assertions.map((a) => a.name).join(' ')}`.toLowerCase();

  return `<tr class="row${failed ? ' fail' : ''}" data-status="${failed ? 'fail' : 'pass'}" data-search="${escapeHtml(search)}">
  <td class="time">${index + 1}</td>
  <td><div class="req">${escapeHtml(row.name)}</div><div class="ep">${escapeHtml(row.url)}</div>${details.join('')}</td>
  <td><span class="method">${escapeHtml(row.method)}</span></td>
  <td><span class="code ${codeClass}">${row.code ?? '—'}</span> <span class="time">${escapeHtml(row.statusText)}</span></td>
  <td class="time">${row.timeMs === null ? '—' : `${row.timeMs} мс`}</td>
  <td>${chips}</td>
</tr>`;
}

function renderCollection(collection) {
  if (collection.status === 'SKIP') {
    return `<section class="coll" data-prefix="${escapeHtml(collection.prefix)}">
  <div class="coll-head">
    <span class="coll-num">${escapeHtml(collection.prefix)}</span>
    <span class="coll-name">${escapeHtml(collection.title)}</span>
    <span class="pill SKIP">SKIP</span>
    <span class="coll-stats">${escapeHtml(collection.skipReason ?? 'не запускалась')}</span>
  </div>
</section>`;
  }

  if (collection.status === 'ERROR') {
    return `<section class="coll" data-prefix="${escapeHtml(collection.prefix)}">
  <div class="coll-head">
    <span class="coll-num">${escapeHtml(collection.prefix)}</span>
    <span class="coll-name">${escapeHtml(collection.title)}</span>
    <span class="pill ERROR">ERROR</span>
    <span class="coll-stats">exit code ${escapeHtml(collection.exitCode ?? '—')}</span>
  </div>
  <div class="empty"><div class="err">${escapeHtml(collection.error ?? 'коллекция не дала результатов')}</div></div>
</section>`;
  }

  const rows = collection.requests.map((row, index) => renderRow(row, index)).join('\n');

  return `<section class="coll" data-prefix="${escapeHtml(collection.prefix)}">
  <div class="coll-head">
    <span class="coll-num">${escapeHtml(collection.prefix)}</span>
    <span class="coll-name">${escapeHtml(collection.title)}</span>
    <span class="pill ${collection.status}">${STATUS_LABEL[collection.status]}</span>
    <span class="coll-stats">${collection.counts.requests} запросов · ${collection.counts.assertions} проверок${collection.counts.failedAssertions ? ` · <b>${collection.counts.failedAssertions} упало</b>` : ''} · ${formatDuration(collection.durationMs)}</span>
  </div>
  <table>
    <thead><tr><th style="width:42px">#</th><th>Запрос</th><th style="width:70px">Метод</th><th style="width:120px">Ответ</th><th style="width:90px">Время</th><th>Проверки</th></tr></thead>
    <tbody>${rows || '<tr><td colspan="6" class="empty">Нет выполненных запросов</td></tr>'}</tbody>
  </table>
</section>`;
}

export function renderHtml(model) {
  const t = model.totals;
  const passRate = t.assertions ? (((t.assertions - t.failedAssertions) / t.assertions) * 100).toFixed(1) : '—';
  const commit = model.git.commit ? escapeHtml(model.git.commit) : '—';
  const branch = model.git.branch ? escapeHtml(model.git.branch) : '—';
  const runLink =
    model.ci.repository && model.ci.runId && model.ci.serverUrl
      ? `${model.ci.serverUrl}/${model.ci.repository}/actions/runs/${model.ci.runId}`
      : null;

  const collectionsHtml = model.collections.map(renderCollection).join('\n');

  return `<!DOCTYPE html>
<html lang="ru">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Postman E2E — ${model.status} — Finance App</title>
<style>${CSS}</style>
</head>
<body>
<div class="wrap">
  <header class="hero">
    <div>
      <h1>Postman E2E · Newman</h1>
      <div class="sub">Finance App · прогон ${escapeHtml(formatDate(model.generatedAt))} · ${t.collections} коллекций · ${t.requests} запросов</div>
    </div>
    <span class="badge ${model.status}">${model.status === 'PASS' ? '✓ ALL PASSED' : '✗ FAILURES'}</span>
  </header>

  <dl class="meta">
    <div><dt>Окружение</dt><dd>${escapeHtml(model.environmentName)}</dd></div>
    <div><dt>baseUrl</dt><dd>${escapeHtml(model.baseUrl)}</dd></div>
    <div><dt>Same Bank</dt><dd>${escapeHtml(model.sameBankBaseUrl)}</dd></div>
    <div><dt>Ветка / commit</dt><dd>${branch} / ${commit}</dd></div>
    <div><dt>connectionId (SQL)</dt><dd>${escapeHtml(model.dataset.connectionId ?? '—')}</dd></div>
    <div><dt>CI run</dt><dd>${runLink ? `<a href="${escapeHtml(runLink)}">#${escapeHtml(model.ci.runId)}</a>` : 'локальный запуск'}</dd></div>
  </dl>

  <div class="tiles">
    <div class="tile"><div class="v">${t.collections}</div><div class="k">коллекций</div></div>
    <div class="tile"><div class="v">${t.requests}</div><div class="k">запросов</div></div>
    <div class="tile ${t.failedRequests ? 'bad' : 'good'}"><div class="v">${t.failedRequests}</div><div class="k">упавших запросов</div></div>
    <div class="tile"><div class="v">${t.assertions}</div><div class="k">проверок</div></div>
    <div class="tile ${t.failedAssertions ? 'bad' : 'good'}"><div class="v">${t.failedAssertions}</div><div class="k">упавших проверок</div></div>
    <div class="tile"><div class="v">${passRate}%</div><div class="k">pass rate</div></div>
    <div class="tile"><div class="v">${formatDuration(t.durationMs)}</div><div class="k">длительность</div></div>
  </div>

  <div class="toolbar">
    <input id="q" type="search" placeholder="Поиск по запросу, endpoint или проверке…" aria-label="Поиск">
    <label><input id="only-failed" type="checkbox"> только упавшие</label>
    <button type="button" data-expand>Раскрыть детали</button>
    <button type="button" data-collapse>Свернуть детали</button>
    <span class="sub">показано: <b id="visible">${t.requests}</b></span>
  </div>

  ${collectionsHtml}

  <p class="note">
    Отчёт собран из JSON-экспортов newman. Коллекции выполнялись в порядке числовых префиксов
    (<code>00 → 16</code>); состояние между ними передаётся через Postman Environment.
    Повторная сборка: <code>node postman/scripts/qa-run.mjs report --out &lt;каталог&gt;</code>.
  </p>
</div>
<script>${JS}</script>
</body>
</html>`;
}

// ---------------------------------------------------------------------------
// JUnit XML
// ---------------------------------------------------------------------------

export function renderJunit(model) {
  const suiteTime = (model.totals.durationMs / 1000).toFixed(3);
  const totalTests = model.collections.reduce(
    (sum, collection) => sum + (collection.status === 'SKIP' ? 1 : Math.max(collection.requests.length, 1)),
    0,
  );

  const suites = model.collections
    .map((collection) => {
      const time = (collection.durationMs / 1000).toFixed(3);
      if (collection.status === 'SKIP') {
        return `  <testsuite name="${escapeXml(collection.name)}" tests="1" failures="0" errors="0" skipped="1" time="0">
    <testcase classname="${escapeXml(collection.name)}" name="collection skipped" time="0">
      <skipped message="${escapeXml(collection.skipReason ?? 'не запускалась')}"/>
    </testcase>
  </testsuite>`;
      }

      if (collection.status === 'ERROR' || collection.requests.length === 0) {
        return `  <testsuite name="${escapeXml(collection.name)}" tests="1" failures="0" errors="1" time="${time}">
    <testcase classname="${escapeXml(collection.name)}" name="collection run" time="${time}">
      <error message="${escapeXml(collection.error ?? 'нет результатов')}">exit code ${escapeXml(collection.exitCode ?? '—')}</error>
    </testcase>
  </testsuite>`;
      }

      const failuresCount = collection.requests.filter((row) => !row.passed).length;
      const cases = collection.requests
        .map((row) => {
          const caseTime = ((row.timeMs ?? 0) / 1000).toFixed(3);
          const failures = row.assertions
            .filter((a) => !a.ok)
            .map((a) => `      <failure message="${escapeXml(a.name)}">${escapeXml(a.error ?? a.name)}</failure>`)
            .join('\n');
          const errors = row.errors
            .map((e) => `      <error message="${escapeXml(e)}">${escapeXml(e)}</error>`)
            .join('\n');
          const body = [failures, errors].filter(Boolean).join('\n');
          return `    <testcase classname="${escapeXml(collection.name)}" name="${escapeXml(row.name)}" time="${caseTime}">
${body || '      <system-out>HTTP ' + (row.code ?? '—') + ' · ' + escapeXml(row.url) + '</system-out>'}
    </testcase>`;
        })
        .join('\n');

      return `  <testsuite name="${escapeXml(collection.name)}" tests="${collection.requests.length}" failures="${failuresCount}" errors="${collection.counts.errors}" time="${time}">
${cases}
  </testsuite>`;
    })
    .join('\n');

  return `<?xml version="1.0" encoding="UTF-8"?>
<testsuites name="postman-newman" tests="${totalTests}" failures="${model.totals.failedAssertions}" errors="${model.totals.errors}" time="${suiteTime}">
${suites}
</testsuites>
`;
}

// ---------------------------------------------------------------------------
// Markdown
// ---------------------------------------------------------------------------

function mdCell(value) {
  return String(value ?? '—').replace(/\|/g, '\\|').replace(/\r?\n/g, ' ');
}

export function renderMarkdown(model) {
  const t = model.totals;
  const lines = [];
  lines.push(`## Postman E2E (newman) — ${model.status === 'PASS' ? '✅ PASS' : '❌ FAIL'}`);
  lines.push('');
  lines.push(`**Окружение:** \`${model.environmentName}\` · **baseUrl:** \`${model.baseUrl}\` · **Same Bank:** \`${model.sameBankBaseUrl}\``);
  if (model.git.branch || model.git.commit) {
    lines.push(`**Ветка:** \`${model.git.branch ?? '—'}\` · **commit:** \`${model.git.commit ?? '—'}\``);
  }
  lines.push(
    `**Коллекций:** ${t.collections} · **запросов:** ${t.requests} · **проверок:** ${t.assertions} · ` +
      `**упало проверок:** ${t.failedAssertions} · **упало запросов:** ${t.failedRequests} · **время:** ${formatDuration(t.durationMs)}`,
  );
  lines.push('');
  lines.push('| № | Коллекция | Запросы | Проверки | Статус | Время |');
  lines.push('|---:|---|---:|---:|---|---:|');
  for (const collection of model.collections) {
    const status =
      collection.status === 'PASS' ? '✅ PASS' : collection.status === 'FAIL' ? '❌ FAIL' : collection.status === 'ERROR' ? '⚠️ ERROR' : '⏭️ SKIP';
    const counts =
      collection.status === 'SKIP'
        ? '—'
        : `${collection.counts.requests} / ${collection.counts.failedRequests}`;
    const checks =
      collection.status === 'SKIP'
        ? '—'
        : `${collection.counts.assertions} / ${collection.counts.failedAssertions}`;
    lines.push(
      `| ${collection.prefix} | ${mdCell(collection.title)} | ${counts} | ${checks} | ${status} | ${formatDuration(collection.durationMs)} |`,
    );
  }
  lines.push('');

  const failures = [];
  for (const collection of model.collections) {
    for (const row of collection.requests) {
      for (const assertion of row.assertions) {
        if (!assertion.ok) {
          failures.push({ collection, row, assertion });
        }
      }
      for (const error of row.errors) {
        failures.push({ collection, row, error });
      }
    }
  }

  if (failures.length) {
    lines.push(`### Упавшие проверки (${failures.length})`);
    lines.push('');
    lines.push('| Коллекция | Запрос | Проверка | Ошибка |');
    lines.push('|---|---|---|---|');
    for (const failure of failures.slice(0, 30)) {
      const what = failure.assertion ? failure.assertion.name : 'request error';
      const error = failure.assertion ? failure.assertion.error : failure.error;
      lines.push(
        `| ${failure.collection.prefix} | ${mdCell(failure.row.name)} | ${mdCell(what)} | ${mdCell(truncate(error ?? '—', 220))} |`,
      );
    }
    if (failures.length > 30) {
      lines.push(`| … | ещё ${failures.length - 30} | | |`);
    }
    lines.push('');
  }

  const errorCollections = model.collections.filter((c) => c.status === 'ERROR');
  if (errorCollections.length) {
    lines.push('### Коллекции без результатов');
    lines.push('');
    for (const collection of errorCollections) {
      lines.push(`- **${collection.prefix} — ${collection.name}**: ${collection.error}`);
    }
    lines.push('');
  }

  lines.push('> Полный отчёт: `report.html` в артефактах прогона. Перезапуск: `node postman/scripts/qa-run.mjs run --reset`.');
  return `${lines.join('\n')}\n`;
}

// ---------------------------------------------------------------------------
// Полный Markdown-отчёт (report.md)
// ---------------------------------------------------------------------------

function statusEmoji(status) {
  return status === 'PASS' ? '✅' : status === 'FAIL' ? '❌' : status === 'ERROR' ? '⚠️' : '⏭️';
}

function codeCell(row) {
  if (row.code === null) return '—';
  return `${row.code} ${row.statusText || ''}`.trim();
}

export function renderFullMarkdown(model) {
  const L = [];
  const line = (text = '') => L.push(text);
  const t = model.totals;

  line(`# Postman E2E (newman) — ${model.status === 'PASS' ? 'PASS' : 'FAIL'}`);
  line();
  line('> **Отчёт о системном прогоне Postman-коллекций.**');
  line('>');
  line(`> **Окружение:** \`${model.environmentName}\` · **baseUrl:** \`${model.baseUrl}\` · **Same Bank:** \`${model.sameBankBaseUrl}\``);
  line(`> **Ветка:** \`${model.git.branch || '—'}\` · **commit:** \`${model.git.commit || '—'}\` · **connectionId:** \`${model.dataset.connectionId || '—'}\``);
  line(`> **Сгенерировано:** ${formatDate(model.generatedAt)}`);
  line();

  line('## Сводка');
  line();
  line('| Показатель | Значение |');
  line('|---|---:|');
  line(`| Коллекций | ${t.collections} |`);
  line(`| Запросов | ${t.requests} |`);
  line(`| Упавших запросов | ${t.failedRequests} |`);
  line(`| Проверок (assertions) | ${t.assertions} |`);
  line(`| Упавших проверок | ${t.failedAssertions} |`);
  line(`| Ошибок запросов/скриптов | ${t.errors} |`);
  line(`| Длительность | ${formatDuration(t.durationMs)} |`);
  line();

  line('## Коллекции');
  line();
  line('| № | Коллекция | Запросы | Проверки | Статус | Время |');
  line('|---:|---|---:|---:|---|---:|');
  for (const collection of model.collections) {
    const requests = collection.status === 'SKIP' ? '—' : `${collection.counts.requests} / ${collection.counts.failedRequests}`;
    const assertions = collection.status === 'SKIP' ? '—' : `${collection.counts.assertions} / ${collection.counts.failedAssertions}`;
    line(
      `| ${collection.prefix} | ${mdCell(collection.title)} | ${requests} | ${assertions} | ` +
        `${statusEmoji(collection.status)} ${collection.status} | ${formatDuration(collection.durationMs)} |`,
    );
  }
  line();
  line('_Формат «запросы» и «проверки»: всего / упало._');
  line();

  line('## Детали по коллекциям');
  line();
  for (const collection of model.collections.filter((item) => item.status !== 'SKIP')) {
    line(`### ${collection.prefix} — ${collection.title} — ${statusEmoji(collection.status)} ${collection.status}`);
    line();

    if (collection.status === 'ERROR') {
      line(`**Коллекция не дала результатов:** ${collection.error ?? 'нет JSON-отчёта'} (exit code ${collection.exitCode ?? '—'}).`);
      line();
      continue;
    }

    line(
      `Запросов: ${collection.counts.requests} · Проверок: ${collection.counts.assertions} · ` +
        `упало проверок: ${collection.counts.failedAssertions} · ${formatDuration(collection.durationMs)}`,
    );
    line();
    line('| # | Запрос | Метод | Endpoint | Код | Время | Проверки |');
    line('|---:|---|---|---|---|---:|---|');
    collection.requests.forEach((row, index) => {
      const checks =
        row.assertions.length === 0
          ? '—'
          : `${row.assertions.filter((a) => a.ok).length}/${row.assertions.length} ${row.passed ? '✓' : '✗'}`;
      line(
        `| ${index + 1} | ${mdCell(row.name)} | \`${row.method}\` | \`${mdCell(row.url)}\` | ` +
          `${codeCell(row)} | ${row.timeMs === null ? '—' : `${row.timeMs} мс`} | ${checks} |`,
      );
    });
    line();

    const failedRows = collection.requests.filter((row) => !row.passed);
    if (failedRows.length) {
      line('**Ошибки и упавшие проверки**');
      line();
      for (const row of failedRows) {
        for (const error of row.errors) {
          line(`- \`${row.name}\`: ${mdCell(error)}`);
        }
        for (const assertion of row.assertions.filter((item) => !item.ok)) {
          line(`- \`${row.name}\` → «${mdCell(assertion.name)}»: ${mdCell(assertion.error ?? '—')}`);
        }
      }
      line();
    }

    const withBodies = failedRows.filter((row) => row.requestBody || row.responseBody);
    if (withBodies.length) {
      line('<details>');
      line('<summary>Тела запросов и ответов упавших шагов</summary>');
      line();
      for (const row of withBodies) {
        line(`#### ${row.name}`);
        line();
        if (row.requestBody) {
          line('```http');
          line(truncate(row.requestBody, 4000));
          line('```');
          line();
        }
        if (row.responseBody) {
          line('```json');
          line(truncate(row.responseBody, 4000));
          line('```');
          line();
        }
      }
      line('</details>');
      line();
    }
  }

  const skipped = model.collections.filter((item) => item.status === 'SKIP');
  if (skipped.length) {
    line('## Пропущенные коллекции');
    line();
    for (const collection of skipped) {
      line(
        `- **${collection.prefix} — ${collection.title}**: ${collection.skipReason ?? 'не запускалась'}`,
      );
    }
    line();
  }

  line('## Артефакты прогона');
  line();
  line('| Файл | Назначение |');
  line('|---|---|');
  line('| `report.html` | Подробный HTML-отчёт (интерактивный) |');
  line('| `report.md` | Этот файл — Markdown-отчёт |');
  line('| `summary.md` | Короткая сводка для CI |');
  line('| `junit.xml` | JUnit для CI |');
  line('| `raw/*.json` | Сырые экспорты newman |');
  line('| `manifest.json` | Метаданные прогона |');
  line();
  line('---');
  line();
  line('_Пересборка: `node postman/scripts/qa-run.mjs report --out <каталог>`._');
  line();

  return `${L.join('\n')}\n`;
}

// ---------------------------------------------------------------------------
// Точка входа
// ---------------------------------------------------------------------------

export function buildReports({ outDir, manifest }) {
  const model = buildModel({ outDir, manifest });

  writeFileSync(join(outDir, 'report.html'), renderHtml(model), 'utf8');
  writeFileSync(join(outDir, 'report.md'), renderFullMarkdown(model), 'utf8');
  writeFileSync(join(outDir, 'junit.xml'), renderJunit(model), 'utf8');
  writeFileSync(join(outDir, 'summary.md'), renderMarkdown(model), 'utf8');
  writeFileSync(join(outDir, 'result.json'), `${JSON.stringify(model, null, 2)}\n`, 'utf8');

  return { model, summary: model };
}
