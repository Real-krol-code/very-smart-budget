#!/usr/bin/env node
/**
 * Static validation of the Postman environment used by qa-run/manual runs.
 * Secrets are intentionally not printed.
 */
import { readFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const scriptDir = dirname(fileURLToPath(import.meta.url));
const file = resolve(scriptDir, '..', 'FinanceApp_Local.postman_environment.json');
const environment = JSON.parse(readFileSync(file, 'utf8').replace(/^\uFEFF/, ''));
const issues = [];

if (!environment.name) issues.push('environment.name is required');
if (!Array.isArray(environment.values)) issues.push('environment.values must be an array');
const entries = Array.isArray(environment.values) ? environment.values : [];
const keys = entries.map((entry) => entry.key);
const duplicates = keys.filter((key, index) => keys.indexOf(key) !== index);
if (duplicates.length) issues.push(`duplicate environment keys: ${[...new Set(duplicates)].join(', ')}`);
const values = new Map(entries.map((entry) => [entry.key, entry.value]));
const required = [
  'baseUrl', 'sameBankBaseUrl', 'sameBankClientId', 'login', 'password',
  'sameBankToken', 'sameNotificationBaseUrl', 'sameNotificationToken',
  'otherUserLogin', 'rateLimitClientIp',
];
for (const key of required) {
  if (!values.get(key)) issues.push(`missing non-empty environment value: ${key}`);
}
for (const key of ['baseUrl', 'sameBankBaseUrl', 'sameNotificationBaseUrl']) {
  try {
    const url = new URL(values.get(key));
    if (!['http:', 'https:'].includes(url.protocol)) issues.push(`${key} must be http(s)`);
  } catch {
    issues.push(`${key} is not a valid URL`);
  }
}
if (/\s/.test(values.get('sameBankClientId') ?? '')) {
  issues.push('sameBankClientId must not contain whitespace');
}
if (!/^\d{1,3}(\.\d{1,3}){3}$/.test(values.get('rateLimitClientIp') ?? '')) {
  issues.push('rateLimitClientIp must be an IPv4 literal');
}

if (issues.length) {
  console.error('Postman environment configuration problems:');
  for (const issue of issues) console.error(`  - ${issue}`);
  process.exit(1);
}
console.log(`OK: environment "${environment.name}", ${entries.length} variables, required keys present`);
