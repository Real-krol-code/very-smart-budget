import { readFileSync, readdirSync } from 'node:fs';
import { join } from 'node:path';

const dir = 'postman/collections';
for (const file of readdirSync(dir).filter((f) => f.endsWith('.json')).sort()) {
  const doc = JSON.parse(readFileSync(join(dir, file), 'utf8'));
  const walk = (items, prefix = '') => {
    for (const item of items ?? []) {
      if (item.item) { walk(item.item, `${prefix}${item.name} / `); continue; }
      for (const event of item.event ?? []) {
        const script = (event.script?.exec ?? []).join('\n');
        try {
          new Function(script);
        } catch (error) {
          console.log(`SYNTAX ${file} :: ${prefix}${item.name} [${event.listen}] -> ${error.message}`);
        }
      }
    }
  };
  walk(doc.item);
}
