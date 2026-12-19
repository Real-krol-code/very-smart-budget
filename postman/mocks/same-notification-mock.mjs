#!/usr/bin/env node
/**
 * same-notification-mock.mjs — QA-заглушка Same Notification Service.
 *
 * Назначение: проверить успешную доставку push из backend без реального
 * внешнего сервиса. Контракт повторяет docs/api/same-notification.openapi.yaml:
 *   POST /v1/push-notifications
 *   Authorization: Bearer <token>
 *   Idempotency-Key: <notificationId>
 *   202 {"status":"ACCEPTED","notificationId":"...","deliveryRequestId":"..."}
 *
 * Дополнительно есть управляющие endpoint для тестов:
 *   GET  /control/state        — режим и все полученные запросы;
 *   POST /control/mode         — accepted | http500 | http429 | timeout | invalidAck;
 *   POST /control/reset        — очистить состояние;
 *   GET  /control/wait?ms=...  — детерминированная задержка для сценариев.
 *
 * Запуск:
 *   PORT=9099 PUSH_TOKEN=qa-push-token node postman/mocks/same-notification-mock.mjs
 *
 * Это тестовая инфраструктура, а не сервис проекта. Она не входит в Docker
 * Compose и не используется production-конфигурацией backend.
 */

import { createServer } from 'node:http';

const PORT = Number(process.env.PORT ?? 9099);
const TOKEN = process.env.PUSH_TOKEN ?? 'qa-push-token';
const modes = new Set(['accepted', 'http500', 'http429', 'timeout', 'invalidAck']);

let mode = 'accepted';
let deliveries = [];
let attempt = 0;

function json(response, status, body, extraHeaders = {}) {
  const payload = JSON.stringify(body);
  response.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(payload),
    ...extraHeaders,
  });
  response.end(payload);
}

async function readBody(request) {
  const chunks = [];
  for await (const chunk of request) chunks.push(chunk);
  return Buffer.concat(chunks).toString('utf8');
}

function authorized(request) {
  return request.headers.authorization === `Bearer ${TOKEN}`;
}

function controlAuthorized(request) {
  return request.headers['x-control-token'] === TOKEN;
}

const server = createServer(async (request, response) => {
  const url = new URL(request.url, `http://127.0.0.1:${PORT}`);

  if (request.method === 'GET' && url.pathname === '/health') {
    return json(response, 200, { status: 'UP', mode });
  }

  if (url.pathname.startsWith('/control')) {
    if (!controlAuthorized(request)) {
      return json(response, 401, { error: 'invalid control token' });
    }
    if (request.method === 'GET' && url.pathname === '/control/state') {
      return json(response, 200, { mode, count: deliveries.length, deliveries });
    }
    if (request.method === 'POST' && url.pathname === '/control/reset') {
      deliveries = [];
      attempt = 0;
      mode = 'accepted';
      return json(response, 200, { mode, count: 0 });
    }
    if (request.method === 'POST' && url.pathname === '/control/mode') {
      let body;
      try {
        body = JSON.parse(await readBody(request));
      } catch {
        return json(response, 400, { error: 'invalid json' });
      }
      if (!modes.has(body.mode)) {
        return json(response, 400, { error: 'unknown mode' });
      }
      mode = body.mode;
      return json(response, 200, { mode });
    }
    if (request.method === 'GET' && url.pathname === '/control/wait') {
      const ms = Math.min(Number(url.searchParams.get('ms') ?? 0), 60_000);
      await new Promise(resolve => setTimeout(resolve, Math.max(0, ms)));
      return json(response, 200, { waitedMs: ms });
    }
    return json(response, 404, { error: 'not found' });
  }

  if (request.method === 'POST' && url.pathname === '/v1/push-notifications') {
    if (!authorized(request)) {
      return json(response, 401, { error: 'invalid or missing bearer token' });
    }
    const idempotencyKey = request.headers['idempotency-key'];
    if (!idempotencyKey) {
      return json(response, 400, { error: 'Idempotency-Key required' });
    }
    let body;
    try {
      body = JSON.parse(await readBody(request));
    } catch {
      return json(response, 400, { error: 'invalid json' });
    }
    if (!body.notificationId || body.notificationId !== idempotencyKey) {
      return json(response, 400, { error: 'notificationId must match Idempotency-Key' });
    }

    attempt += 1;
    const record = {
      attempt,
      idempotencyKey,
      notificationId: body.notificationId,
      recipientId: body.recipientId ?? null,
      type: body.type ?? null,
      text: body.text ?? null,
      receivedAt: new Date().toISOString(),
      mode,
      status: null,
    };
    deliveries.push(record);

    if (mode === 'http500') {
      record.status = 500;
      return json(response, 500, { error: 'injected http 500' });
    }
    if (mode === 'http429') {
      record.status = 429;
      return json(response, 429, { error: 'injected http 429' }, { 'Retry-After': '1' });
    }
    if (mode === 'timeout') {
      await new Promise(resolve => setTimeout(resolve, 8_000));
      record.status = 202;
      return json(response, 202, {
        status: 'ACCEPTED',
        notificationId: body.notificationId,
        deliveryRequestId: `slow-${attempt}`,
      });
    }
    if (mode === 'invalidAck') {
      record.status = 202;
      return json(response, 202, {
        status: 'ACCEPTED',
        notificationId: '00000000-0000-4000-8000-000000000000',
        deliveryRequestId: `bad-${attempt}`,
      });
    }

    record.status = 202;
    return json(response, 202, {
      status: 'ACCEPTED',
      notificationId: body.notificationId,
      deliveryRequestId: `delivery-${attempt}`,
    });
  }

  json(response, 404, { error: 'not found' });
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(`[same-notification-mock] listening on http://0.0.0.0:${PORT} (token ${TOKEN})`);
});
