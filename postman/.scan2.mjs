import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

const dir = 'postman/collections';
for (const file of readdirSync(dir).filter((f) => f.endsWith('.json')).sort()) {
  const doc = JSON.parse(readFileSync(join(dir, file), 'utf8'));
  const rootEvents = doc.event ?? [];
  if (rootEvents.length) {
    console.log(`\n${file}: collection-level events = ${rootEvents.map((e) => e.listen).join(', ')}`);
    for (const event of rootEvents) {
      for (const line of event.script?.exec ?? []) console.log('   ', line);
    }
  }
  // Ищем повторное объявление const/let между collection-level и item-level.
  const rootScript = rootEvents.flatMap((e) => e.script?.exec ?? []).join('\n');
  const declared = [...rootScript.matchAll(/\b(?:const|let)\s+([A-Za-z_$][\w$]*)/g)].map((m) => m[1]);
  if (!declared.length) continue;
  for (const item of doc.item ?? []) {
    const script = (item.event ?? []).flatMap((e) => e.script?.exec ?? []).join('\n');
    const dupes = declared.filter((name) => new RegExp(`\\b(?:const|let)\\s+${name.replace(/\$/g, '\\$')}\\b`).test(script));
    if (dupes.length) console.log(`DUPLICATE in ${file} :: ${item.name} -> ${dupes.join(', ')}`);
  }
}
