#!/usr/bin/env node
/**
 * check-collections.mjs — статическая проверка скриптов Postman-коллекций.
 * Запуск: npm run check:collections (из каталога postman).
 */

import { readdirSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';
import { validateCollectionScripts } from './lib/collection-check.mjs';

const SCRIPT_DIR = dirname(fileURLToPath(import.meta.url));
const COLLECTIONS_DIR = resolve(SCRIPT_DIR, '..', 'collections');

const collections = readdirSync(COLLECTIONS_DIR)
  .filter((name) => name.endsWith('.postman_collection.json'))
  .sort()
  .map((file) => ({ file, path: join(COLLECTIONS_DIR, file) }));

const issues = validateCollectionScripts(collections);

if (issues.length) {
  console.error('Проблемы в скриптах коллекций:');
  for (const issue of issues) console.error(`  - ${issue}`);
  process.exit(1);
}

console.log(`OK: ${collections.length} коллекций, скрипты валидны (нет зарезервированных имён)`);
