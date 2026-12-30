// Where a tip is on the map. In this order: what its page says, its address, the name of the place, and an address found by searching.
// Without any of those it is the middle of the town, and the tip says so with `near`.
// The points come from OpenStreetMap (Nominatim), which allows one question a second: https://operations.osmfoundation.org/policies/nominatim/

/** Lisbon and what is around it: west, north, east, south. A point outside it is a mistake. */
const AREA = [-9.55, 39.1, -8.75, 38.4];

export const pointAt = (lat, lng) => {
  const [y, x] = [lat, lng].map((value) => (value === null || value === undefined || value === '' ? NaN : Number(value)));
  return x >= AREA[0] && x <= AREA[2] && y >= AREA[3] && y <= AREA[1] ? { lat: y, lng: x } : null;
};

const flat = (text) => text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/(?<=\p{L})['’.](?=\p{L})/gu, '');
const words = (text) => flat(text).match(/[\p{L}\d]+/gu) ?? [];
const EMPTY = new Set(['de', 'da', 'do', 'das', 'dos', 'e', 'a', 'o', 'em', 'no', 'na', 'the', 'of', 'bar', 'clube', 'club', 'sala', 'lisboa', 'lisbon', 'portugal', 's', 'sao', 'santo', 'santa']);

/** Whether the point that came back is what was asked for: most of the words are in it. For a place they have to be in its name, for a street in the address. */
export function isSame(name, found, address = '') {
  const asked = words(name).filter((word) => !EMPTY.has(word));
  const has = new Set(words([found.name, address, found.type, ...Object.values(found.namedetails ?? {})].join(' ')));
  return asked.length > 0 && asked.filter((word) => has.has(word)).length / asked.length > 0.6;
}

/** The ways to ask for a place, the most exact one first: "Sintra, Jardim da Correnteza (Alameda ...)" is also "Jardim da Correnteza". */
export function namesOf(place) {
  const clean = place.replace(/\([^)]*\)/g, ' ').replace(/\s+/g, ' ').trim();
  const first = clean.split(/\s[-–|•]\s|\s•|[;|]/)[0].trim();
  const bare = first.replace(/(?<!\p{L})(clube|club|bar)(?!\p{L})/giu, ' ').replace(/\s+/g, ' ').trim();
  return [...new Set([clean, first, bare, ...first.split(',').map((part) => part.trim())])].filter((name) => name.length > 3);
}

export function places({ fetch = globalThis.fetch, search, model, wait = (ms) => new Promise((done) => setTimeout(done, ms)), log = () => {} } = {}) {
  const cache = new Map();

  async function ask(query) {
    if (cache.has(query)) return cache.get(query);
    await wait(1100);
    const response = await fetch(`https://nominatim.openstreetmap.org/search?${new URLSearchParams({
      q: query, format: 'jsonv2', limit: '3', namedetails: '1', countrycodes: 'pt', viewbox: AREA.join(','), bounded: '1',
    })}`, { headers: { 'user-agent': 'events-reader/1.0 (personal use)' }, signal: AbortSignal.timeout(20_000) });
    if (!response.ok) throw new Error(`the map service answered ${response.status}`);
    const found = await response.json();
    cache.set(query, found);
    return found;
  }

  const isTown = (found) => /^(city|town|village|suburb|municipality|county|state|city_district|borough|quarter|neighbourhood)$/.test(found.addresstype);

  async function byAddress(address, town) {
    // Without the floor, the postcode and what is in brackets, which it does not know.
    const street = address.replace(/\([^)]*\)/g, ' ').split(',').map((part) => part.trim()).filter((part) => part && !/^\d{4}-\d{3}|^(piso|loja|r\/c|\d+º)/i.test(part)).slice(0, 2).join(' ');
    if (!street) return null;
    const found = (await ask([street, town].filter(Boolean).join(', '))).find((one) => !isTown(one) && isSame(street.replace(/\b\d+\w?\b/g, ''), one, one.display_name));
    return found ? pointAt(found.lat, found.lon) : null;
  }

  async function byName(place, town) {
    for (const name of namesOf(place)) {
      if (town && flat(name) === flat(town)) continue;
      const found = (await ask([name, town].filter(Boolean).join(', '))).find((one) => !isTown(one) && isSame(name, one));
      if (found) return pointAt(found.lat, found.lon);
    }
    return null;
  }

  async function bySearch(place, town) {
    if (!search) return null;
    const { text } = await search({
      use: 'place', model, query: `morada ${place} ${town ?? ''}`,
      instruction: 'Search for the street address of this place in or near Lisbon, Portugal, with one search. If it names several places, take the first. Answer with only the street and the number, a comma, and the town, such as "Rua da Rosa 10, Lisboa". Answer "unknown" if the results do not say it.',
    });
    const line = text.trim().split('\n')[0];
    if (/unknown/i.test(line) || line.length > 120) return null;
    log(`   address of ${place}: ${line}`);
    const [street, ...rest] = line.split(',');
    return byAddress(street, rest.at(-1)?.trim() || town);
  }

  /** Gives { lat, lng, near }, or null when even the town is unknown. */
  return async function locate({ geo, address, place, area }) {
    if (geo) return { ...geo, near: false };
    for (const [way, value] of [[byAddress, address], [byName, place], [bySearch, place]]) {
      if (!value) continue;
      try {
        const point = await way(value, area);
        if (point) return { ...point, near: false };
      } catch (error) { log(`   place ${value}: ${error.message}`); }
    }
    if (!area) return null;
    const town = (await ask(area).catch(() => []))[0];
    const point = town && pointAt(town.lat, town.lon);
    return point ? { ...point, near: true } : null;
  };
}
