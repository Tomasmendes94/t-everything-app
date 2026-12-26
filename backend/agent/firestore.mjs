// T's database over Google's REST interface, with plain objects in and out. The service's own identity is not
// held back by firestore.rules, so what a caller may reach is decided in data.mjs and server.mjs.

export function firestore({ project, accessToken, fetch = globalThis.fetch, host = 'https://firestore.googleapis.com' }) {
  const root = `projects/${project}/databases/(default)/documents`;

  async function call(method, path, body) {
    const response = await fetch(`${host}/v1/${path}`, {
      method,
      signal: AbortSignal.timeout(10_000),
      headers: { authorization: `Bearer ${await accessToken()}`, 'content-type': 'application/json' },
      body: body && JSON.stringify(body),
    });
    // The body of an error can quote what is in the database, so only the status goes on.
    if (!response.ok) throw Object.assign(new Error(`Firestore answered ${response.status}`), { status: response.status });
    return response.json();
  }

  return {
    /** Null when there is no such document. */
    async get(path) {
      try {
        return document(await call('GET', `${root}/${encoded(path)}`));
      } catch (e) {
        if (e.status === 404) return null;
        throw e;
      }
    },

    async create(collection, id, fields) {
      const { parent, name } = split(collection);
      await call('POST', `${root}/${encoded(parent)}/${name}?documentId=${encodeURIComponent(id)}`, { fields: encode(fields).mapValue.fields });
    },

    /** Only if it has not changed since [document] was read. */
    async deleteUnchanged(collection, { id, updateTime }) {
      await call('DELETE', `${root}/${encoded(`${collection}/${id}`)}?currentDocument.updateTime=${encodeURIComponent(updateTime)}`);
    },

    /**
     * At most [limit] documents. With [dated] the newest first, by their field `date`, [from] and [to] included.
     * [after] is the { id, date } of the last one you have.
     */
    async list(collection, { dated = false, from, to, limit, after }) {
      const { parent, name } = split(collection);
      const path = `${root}/${parent}`;
      const date = { fieldPath: 'date' };
      const filters = [['GREATER_THAN_OR_EQUAL', from], ['LESS_THAN_OR_EQUAL', to]].filter(([, day]) => day)
        .map(([op, day]) => ({ fieldFilter: { field: date, op, value: { stringValue: day } } }));
      const direction = dated ? 'DESCENDING' : 'ASCENDING';
      const reference = after && { referenceValue: `${path}/${name}/${after.id}` };
      const rows = await call('POST', `${root}/${encoded(parent)}:runQuery`, {
        structuredQuery: {
          from: [{ collectionId: name }],
          ...(filters.length ? { where: { compositeFilter: { op: 'AND', filters } } } : {}),
          orderBy: [...(dated ? [{ field: date, direction }] : []), { field: { fieldPath: '__name__' }, direction }],
          ...(after ? { startAt: { before: false, values: [...(dated ? [{ stringValue: after.date }] : []), reference] } } : {}),
          limit,
        },
      });
      return rows.filter((row) => row.document).map((row) => document(row.document));
    },
  };
}

const encoded = (path) => path.split('/').map(encodeURIComponent).join('/');

function split(collection) {
  const at = collection.lastIndexOf('/');
  return { parent: collection.slice(0, at), name: collection.slice(at + 1) };
}

const document = ({ name, fields = {}, updateTime }) => ({ id: name.slice(name.lastIndexOf('/') + 1), fields: decode({ mapValue: { fields } }), updateTime });

export function encode(value) {
  if (value === null) return { nullValue: null };
  if (typeof value === 'string') return { stringValue: value };
  if (typeof value === 'boolean') return { booleanValue: value };
  if (Number.isInteger(value)) return { integerValue: String(value) };
  if (typeof value === 'number') return { doubleValue: value };
  if (Array.isArray(value)) return { arrayValue: { values: value.map(encode) } };
  const fields = Object.entries(value).filter(([, v]) => v !== undefined).map(([k, v]) => [k, encode(v)]);
  return { mapValue: { fields: Object.fromEntries(fields) } };
}

export function decode(value) {
  if ('mapValue' in value) return Object.fromEntries(Object.entries(value.mapValue.fields ?? {}).map(([k, v]) => [k, decode(v)]));
  if ('arrayValue' in value) return (value.arrayValue.values ?? []).map(decode);
  if ('integerValue' in value) return Number(value.integerValue);
  return Object.values(value)[0];
}
