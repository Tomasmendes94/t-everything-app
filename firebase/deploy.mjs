// Publishes firestore.rules to the real project, with the real owner in place of the stand-in.
// Needs T_PROJECT, T_OWNER_EMAIL and T_ACCESS_TOKEN (gcloud auth print-access-token).
import { readFileSync } from 'node:fs';

const { T_PROJECT: project, T_OWNER_EMAIL: owner, T_ACCESS_TOKEN: token } = process.env;
if (!project || !token || !/^[^\s'\\]+@[^\s'\\]+$/.test(owner ?? '')) throw new Error('Set T_PROJECT, T_OWNER_EMAIL and T_ACCESS_TOKEN');

const content = readFileSync(new URL('firestore.rules', import.meta.url), 'utf8').replaceAll('owner@example.com', owner);
const api = 'https://firebaserules.googleapis.com/v1/';

async function call(method, path, body) {
  const response = await fetch(api + path, {
    method,
    headers: { authorization: `Bearer ${token}`, 'x-goog-user-project': project, 'content-type': 'application/json' },
    body: JSON.stringify(body),
  });
  if (!response.ok) throw Object.assign(new Error(await response.text()), { status: response.status });
  return response.json();
}

const ruleset = await call('POST', `projects/${project}/rulesets`, { source: { files: [{ name: 'firestore.rules', content }] } });
const release = { name: `projects/${project}/releases/cloud.firestore`, rulesetName: ruleset.name };
try {
  await call('PATCH', release.name, { release });
} catch (e) {
  if (e.status !== 404) throw e;
  await call('POST', `projects/${project}/releases`, release);
}
console.log('Rules are live:', ruleset.name);
