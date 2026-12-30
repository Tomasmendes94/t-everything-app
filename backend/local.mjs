// What the jobs need when they run on the owner's own computer instead of Cloud Run: the settings and the gcloud login of that computer.
// private/jobs.env, which is not in the repo, has T_PROJECT, T_AGENT_URL, GCLOUD (the path of gcloud) and T_LOGIN (the end of the login to use,
// for a gcloud that has more than one).
import { execFile } from 'node:child_process';
import { fileURLToPath } from 'node:url';

process.loadEnvFile(fileURLToPath(new URL('../private/jobs.env', import.meta.url)));
export const { T_PROJECT: project, T_AGENT_URL: agentUrl } = process.env;
const { T_LOGIN = '', GCLOUD = 'gcloud' } = process.env;
if (!project || !agentUrl) throw new Error('private/jobs.env needs T_PROJECT and T_AGENT_URL');

// On Windows gcloud is a .cmd, which only a shell can start. Nothing here comes from outside.
const run = (...args) => new Promise((done, fail) => {
  execFile(`"${GCLOUD}"`, [...args, '--quiet'], { shell: true, timeout: 60_000 }, (error, out) => {
    // The error of execFile quotes what was printed, so only this goes on.
    if (error || !out.trim()) fail(new Error(`gcloud ${args[0]} failed. Is it there and signed in?`));
    else done(out.trim());
  });
});

let login;
async function gcloud(...args) {
  login ??= run('auth', 'list', '"--format=value(account)"').then((all) => all.split(/\s+/).find((one) => one.endsWith(T_LOGIN)));
  if (!await login) throw new Error('gcloud is not signed in with the login of T_LOGIN');
  return run(...args, `--account=${await login}`, `--project=${project}`);
}

/** An access token of the owner. gcloud's are good for an hour; this asks again well before that. */
export function ownerToken() {
  let token;
  let until = 0;
  return () => {
    if (Date.now() > until) {
      until = Date.now() + 20 * 60_000;
      token = gcloud('auth', 'print-access-token');
      token.catch(() => { until = 0; });
    }
    return token;
  };
}

export const alertKey = () => gcloud('secrets', 'versions', 'access', 'latest', '--secret=t-alert-key');
