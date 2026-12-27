// The real thing, on Cloud Run. Settings: T_PROJECT, T_ALERT_KEY and, to let agents read T's data or
// get login codes, T_READ_KEY and T_CODE_KEY.
import { firestore } from './firestore.mjs';
import { serviceAccountToken } from './identity.mjs';
import { pushMessages } from './push.mjs';
import { agentServer } from './server.mjs';

const { T_PROJECT: project, T_ALERT_KEY: alertKey, T_READ_KEY: readKey, T_CODE_KEY: codeKey, PORT: port = '8080' } = process.env;
if (!project) throw new Error('T_PROJECT has to be set');

const accessToken = serviceAccountToken();
agentServer({ database: firestore({ project, accessToken }), push: pushMessages({ project, accessToken }), alertKey, readKey, codeKey }).listen(Number(port));
