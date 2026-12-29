// T's database over Google's REST interface, with plain objects in and out, as in ../agent/firestore.mjs. The job's own
// identity is not held back by firestore.rules: what it reads and writes is decided in job.mjs and week.mjs.

export function firestore({ project, accessToken, fetch = globalThis.fetch, host = 'https://firestore.googleapis.com' }) {
  const root = `projects/${project}/databases/(default)/documents`;

  async function call(method, path, body) {
    const response = await fetch(`${host}/v1/${path}`, {
      method,
      signal: AbortSignal.timeout(20_000),
      headers: { authorization: `Bearer ${await accessToken()}`, 'content-type': 'application/json' },
      body: body && JSON.stringify(body),
    });
    if (response.ok) return response.json();
    // The body of an error can quote what is in the database, so only the status goes on.
    const status = (await response.json().catch(() => ({}))).error?.status;
    const conflict = ['FAILED_PRECONDITION', 'ABORTED', 'ALREADY_EXISTS'].includes(status) || (method === 'POST' && status === 'NOT_FOUND');
    throw Object.assign(new Error(`Firestore answered ${response.status}`), { status: response.status, conflict });
  }

  return {
    /** Null when there is no such document. */
    async get(path) {
      try {
        const { fields = {}, updateTime } = await call('GET', `${root}/${path.split('/').map(encodeURIComponent).join('/')}`);
        return { fields: decode({ mapValue: { fields } }), updateTime };
      } catch (e) {
        if (e.status === 404) return null;
        throw e;
      }
    },

    /** The documents of [collection] with a field `date` from [from] on. */
    async since(collection, from) {
      const at = collection.lastIndexOf('/');
      const rows = await call('POST', `${root}/${collection.slice(0, at)}:runQuery`, {
        structuredQuery: {
          from: [{ collectionId: collection.slice(at + 1) }],
          where: { fieldFilter: { field: { fieldPath: 'date' }, op: 'GREATER_THAN_OR_EQUAL', value: { stringValue: from } } },
          limit: 2000,
        },
      });
      return rows.filter((row) => row.document).map(({ document: { name, fields = {} } }) => ({ id: name.slice(name.lastIndexOf('/') + 1), ...decode({ mapValue: { fields } }) }));
    },

    /** Each write is made by [set] or [remove]. All or nothing: throws an error with `conflict` when a document is not as expected. */
    commit: (...writes) => call('POST', `${root}:commit`, { writes: writes.map((write) => write(root)) }),
  };
}

/**
 * Replaces the document, or with [only] just those fields; one of those that is not in [fields] is removed.
 * With [since], the answer of get, only if nobody changed the document after that.
 */
export const set = (path, fields, { only, since } = {}) => (root) => ({
  update: { name: `${root}/${path}`, fields: encode(fields).mapValue.fields },
  ...(only ? { updateMask: { fieldPaths: only } } : {}),
  ...(since === undefined ? {} : { currentDocument: since ? { updateTime: since.updateTime } : { exists: false } }),
});

export const remove = (path) => (root) => ({ delete: `${root}/${path}` });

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
