// The real thing, on Cloud Run. Settings: T_PROJECT and T_OWNER_EMAIL.
import { ownerCheck } from './auth.mjs';
import { pageFiles } from './files.mjs';
import { shareServer } from './server.mjs';

const { T_PROJECT: project, T_OWNER_EMAIL: owner, PORT: port = '8080' } = process.env;

shareServer({ isOwner: ownerCheck({ project, owner }), files: pageFiles() }).listen(Number(port));
