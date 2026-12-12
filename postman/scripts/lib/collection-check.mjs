/**
 * collection-check.mjs — быстрые статические проверки скриптов Postman.
 *
 * Ловит две ошибки, которые иначе всплывают только во время прогона:
 *   1) синтаксис test/prerequest-скрипта (например, дубли `const` внутри скрипта);
 *   2) объявление переменной с именем, зарезервированным песочницей Postman.
 *      Например, `const data = ...` падает с "Identifier 'data' has already been
 *      declared", потому что `data` — глобальная переменная итерации.
 */

import { readFileSync } from 'node:fs';

export const RESERVED_SANDBOX_GLOBALS = new Set([
  'data',
  'iteration',
  'environment',
  'globals',
  'collectionVariables',
  'request',
  'response',
  'responseBody',
  'responseHeaders',
  'responseCookies',
  'tests',
  'pm',
  'require',
  '_',
  'CryptoJS',
  'xml2js',
  'cheerio',
  'tv4',
  'ajv',
  'chai',
  'postman',
  'setTimeout',
  'console',
]);

const DECLARATION = /^\s*(?:const|let|var)\s+([A-Za-z_$][\w$]*)/;

export function validateCollectionScripts(collections) {
  const issues = [];

  for (const collection of collections) {
    const doc = JSON.parse(readFileSync(collection.path, 'utf8').replace(/^\uFEFF/, ''));

    for (const item of doc.item ?? []) {
      if (item.item) continue; // папки не поддерживаются: плоская структура

      for (const event of item.event ?? []) {
        const lines = event.script?.exec ?? [];
        const script = lines.join('\n');
        const label = `${collection.file} :: ${item.name} [${event.listen ?? 'event'}]`;

        try {
          // Компиляция без выполнения: ловит SyntaxError (в т.ч. повторный const).
          new Function(script);
        } catch (error) {
          issues.push(`${label}: синтаксис — ${error.message}`);
          continue;
        }

        for (const line of lines) {
          const match = DECLARATION.exec(line);
          if (match && RESERVED_SANDBOX_GLOBALS.has(match[1])) {
            issues.push(
              `${label}: '${match[1]}' — зарезервированное имя песочницы Postman, переименуйте переменную`,
            );
          }
        }
      }
    }
  }

  return issues;
}
