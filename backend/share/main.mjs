// The real thing, on Cloud Run. Setting: T_SHARE_KEY.
import { keyCheck } from './auth.mjs';
import { pageFiles } from './files.mjs';
import { shareServer } from './server.mjs';

const { T_SHARE_KEY: key, PORT: port = '8080' } = process.env;

shareServer({ mayGive: keyCheck(key), files: pageFiles() }).listen(Number(port));
