import { readFileSync, readdirSync } from 'node:fs';
import { extname } from 'node:path';

const TYPES = { '.html': 'text/html; charset=utf-8', '.css': 'text/css', '.js': 'text/javascript', '.mjs': 'text/javascript', '.ttf': 'font/ttf' };

/** The libraries that the page uses. */
const LIBRARIES = ['@hpke/core', '@hpke/common', 'qrcode-generator'];

/**
 * All that the page consists of, by path. Read once, so a request can ask for nothing else.
 *
 * A browser does not know where `@hpke/core` is. It can be told in the page itself, but then the page needs script inside it, which it does not
 * allow. So the paths go into the files here.
 */
export function pageFiles() {
  const files = new Map();
  const add = (path, folder) => {
    for (const name of readdirSync(folder, { recursive: true }).map((name) => name.replaceAll('\\', '/'))) {
      const type = TYPES[extname(name)];
      if (!type) continue;
      const body = readFileSync(new URL(name, folder));
      files.set(path + name, { type, body: type === TYPES['.js'] ? withPaths(body.toString('utf8')) : body });
    }
  };
  add('/', new URL('page/', import.meta.url));
  for (const library of LIBRARIES) add(new URL('./', pathOf(library)).pathname, new URL('./', import.meta.resolve(library)));
  files.set('/', files.get('/index.html'));
  return files;
}

/** Such as /lib/@hpke/core/esm/mod.js. */
const pathOf = (library) => new URL(import.meta.resolve(library).split('/node_modules/').pop(), 'http://t/lib/');

const withPaths = (script) => script.replace(/\bfrom (["'])([^"'./][^"']*)\1/g, (whole, quote, library) =>
  LIBRARIES.includes(library) ? `from ${quote}${pathOf(library).pathname}${quote}` : whole);
