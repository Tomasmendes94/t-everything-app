// Opening pages of the web. Everything that comes back is untrusted text.

const blocks = /<\/?(p|div|li|ul|ol|h[1-6]|br|tr|td|section|article|header|footer|time|dd|dt|figure|option)\b[^>]*>/gi;
const named = { amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ', ndash: '-', mdash: '-', hellip: '...', euro: '€',
  ordm: 'º', ordf: 'ª', deg: '°', laquo: '«', raquo: '»', lsquo: '‘', rsquo: '’', ldquo: '“', rdquo: '”', bull: '•', middot: '·' };
const accents = { acute: '\u0301', grave: '\u0300', circ: '\u0302', tilde: '\u0303', uml: '\u0308', cedil: '\u0327' };

export function decode(text) {
  return text.replace(/&(#x[\da-f]+|#\d+|\w+);/gi, (whole, code) => {
    if (code[0] === '#') {
      const point = /^#x/i.test(code) ? parseInt(code.slice(2), 16) : Number(code.slice(1));
      return point > 0 && point <= 0x10ffff ? String.fromCodePoint(point) : ' ';
    }
    const accent = code.match(/^([a-z])(acute|grave|circ|tilde|uml|cedil)$/i);
    if (accent) return (accent[1] + accents[accent[2].toLowerCase()]).normalize('NFC');
    return named[code] ?? whole;
  });
}

export const plain = (html) => decode(String(html ?? '').replace(/<[^>]*>/g, ' ')).replace(/\s+/g, ' ').trim();

function htmlToText(html) {
  return decode(html
    .replace(/<!--[\s\S]*?-->/g, '')
    .replace(/<(script|style|noscript|svg|nav|template|iframe)\b[\s\S]*?<\/\1>/gi, ' ')
    .replace(blocks, '\n').replace(/<[^>]*>/g, ' '))
    .replace(/[^\S\n]+/g, ' ').replace(/ ?\n[ \n]*/g, '\n').trim();
}

/** Every schema.org event in the page's JSON-LD, wherever it is nested. */
export function structuredEvents(html) {
  const found = [];
  const walk = (value) => {
    if (Array.isArray(value)) return value.forEach(walk);
    if (!value || typeof value !== 'object') return;
    if ([value['@type']].flat().some((type) => /(Event|Festival)$/.test(type ?? '')) && value.startDate) found.push(value);
    Object.values(value).forEach(walk);
  };
  for (const [, json] of html.matchAll(/<script[^>]*ld\+json[^>]*>([\s\S]*?)<\/script>/gi)) {
    try { walk(JSON.parse(json.replace(/[\u0000-\u001f]+/g, ' '))); } catch { /* the site's own mistake: the text is still there */ }
  }
  return found;
}

export function nextData(html) {
  const json = html.match(/id="__NEXT_DATA__"[^>]*>([\s\S]*?)<\/script>/)?.[1];
  return json ? JSON.parse(json) : null;
}

/** The picture that a page gives for when it is shared, or null. Only https: Android loads nothing else. */
function pictureOf(html, url) {
  const tag = html.match(/<meta\b[^>]*(?:property|name)\s*=\s*["'](?:og:image(?::secure_url)?|twitter:image)["'][^>]*>/i)?.[0];
  return pictureAt(tag?.match(/\bcontent\s*=\s*(?:"([^"]*)"|'([^']*)')/i)?.slice(1).find(Boolean), url);
}

// Made by a program, with the title in letters: next to the title it says nothing. T then shows the icon of the kind.
const titleCard = /\/og(\.php|\/|\?|$)/i;

export function pictureAt(address, base) {
  if (typeof address !== 'string' || !address.trim()) return null;
  try {
    const target = new URL(decode(address.trim()), base).href.replace(/^http:/, 'https:');
    return isPublic(target) && !titleCard.test(target) && target.length <= 1000 ? target : null;
  } catch { return null; }
}

function readPage(url, html) {
  const main = html.match(/<(main|article)\b[\s\S]*<\/\1>/i)?.[0];
  const mainText = main ? htmlToText(main) : '';
  const linksOf = (part, unnamed = false) => {
    const links = new Map();
    const bareLinks = new Set();
    for (const [, href, inner] of part.matchAll(/<a\b[^>]*?href\s*=\s*["']([^"'#]+)["'][^>]*>([\s\S]*?)<\/a>/gi)) {
      let text = plain(inner).slice(0, 90);
      try {
        const target = new URL(decode(href), url).href;
        // A picture that links has no words of its own; the address has some.
        const bare = text.length <= 3;
        if (unnamed && bare) text = decodeURIComponent(new URL(target).pathname.split('/').filter((part) => /\p{L}/u.test(part)).pop() ?? '').replaceAll('-', ' ');
        if (text.length > 3 && /^https?:/.test(target) && (!links.has(target) || (!bare && bareLinks.delete(target)))) {
            links.set(target, text);
            if (bare) bareLinks.add(target);
          }
      } catch { /* not a link */ }
    }
    return [...links].map(([href, text]) => ({ href, text }));
  };
  return {
    url,
    title: plain(html.match(/property=["']og:title["'][^>]*content="([^"]*)"/i)?.[1] ?? html.match(/<title[^>]*>([\s\S]*?)<\/title>/i)?.[1]),
    text: mainText.length > 600 ? mainText : htmlToText(html.replace(/^[\s\S]*?<body/i, '<body')),
    events: structuredEvents(html),
    image: pictureOf(html, url),
    links: linksOf(main && mainText.length > 600 ? main : html),
    allLinks: linksOf(html, true),
  };
}

/** Only addresses on the public web: a link in a page must not reach this PC or the cloud's own servers. */
export function isPublic(address) {
  let url;
  try { url = new URL(address); } catch { return false; }
  return /^https?:$/.test(url.protocol) && !url.port && !url.username && /\.[a-z]{2,}$/i.test(url.hostname) &&
    !/\.(internal|local|localhost|home|lan|arpa)$/i.test(url.hostname);
}

export function web({ fetch = globalThis.fetch, timeout = 15_000, maxBytes = 4_000_000 } = {}) {
  const refused = new Set(['ra.co', 'shotgun.live']); // these refused a plain request; found through search only
  const cache = new Map();
  const host = (address) => new URL(address).hostname.replace(/^www\./, '');

  // At most three requests at a time to one site.
  const queues = new Map();
  async function inTurn(key, work) {
    const queue = queues.get(key) ?? { busy: 0, waiting: [] };
    queues.set(key, queue);
    if (queue.busy >= 3) await new Promise((go) => queue.waiting.push(go));
    else queue.busy++;
    try { return await work(); } finally {
      const next = queue.waiting.shift();
      if (next) next();
      else queue.busy--;
    }
  }
  const get = (address, headers) => (isPublic(address) ? inTurn(host(address), () => request(address, headers)) : Promise.reject(new Error('not a public address')));

  async function request(address, headers = {}) {
    let url = address;
    for (let hop = 0; hop < 6; hop++) {
      if (!isPublic(url)) throw new Error('not a public address');
      if (refused.has(host(url))) throw new Error(`${host(url)} refuses programs; use what the search says and another page`);
      const response = await fetch(url, {
        redirect: 'manual', signal: AbortSignal.timeout(timeout),
        headers: { 'user-agent': 'events-reader/1.0 (personal use)', 'accept-language': 'pt-PT,pt;q=0.9,en;q=0.8', ...headers },
      });
      if (response.status >= 300 && response.status < 400 && response.headers.get('location')) {
        url = new URL(response.headers.get('location'), url).href;
        continue;
      }
      if ([401, 403, 429].includes(response.status)) refused.add(host(url));
      if (!response.ok) throw new Error(`the page answered ${response.status}`);
      if (!/html|json|text|xml/.test(response.headers.get('content-type') ?? 'text')) throw new Error('not a text page');
      const chunks = [];
      let size = 0;
      for await (const chunk of response.body) {
        chunks.push(chunk);
        if ((size += chunk.length) > maxBytes) break;
      }
      return { url, body: Buffer.concat(chunks).toString('utf8') };
    }
    throw new Error('too many redirects');
  }

  return {
    get,
    /** Where a redirect leads, without opening the page it leads to. */
    async resolve(address) {
      const response = await fetch(address, { redirect: 'manual', signal: AbortSignal.timeout(timeout) });
      return response.headers.get('location') ?? address;
    },
    open(address) {
      if (!cache.has(address)) cache.set(address, get(address).catch((error) => {
        if (error.name !== 'TimeoutError' && error.message !== 'fetch failed') throw error;
        return get(address); // once more
      }).then(({ url, body }) => readPage(url, body)));
      return cache.get(address);
    },
  };
}
