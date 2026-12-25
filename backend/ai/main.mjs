// The real thing, on Cloud Run. Settings: T_PROJECT, T_OWNER_EMAIL and, to change a model, T_MODELS. For the bank
// connection also T_BANK_APP_ID, T_BANK_KEY (the private key, PEM) and T_BANK_REDIRECT (.../bank/return).
import { ownerCheck } from './auth.mjs';
import { enableBanking } from './bank.mjs';
import { aiServer } from './server.mjs';
import { defaultModels } from './tasks.mjs';
import { serviceAccountToken, vertex } from './vertex.mjs';

const { T_PROJECT: project, T_OWNER_EMAIL: owner, T_MODELS: models, PORT: port = '8080' } = process.env;
const { T_BANK_APP_ID: appId, T_BANK_KEY: key, T_BANK_REDIRECT: redirect } = process.env;

aiServer({
  isOwner: ownerCheck({ project, owner }),
  providers: { vertex: vertex({ project, accessToken: serviceAccountToken() }) },
  bank: appId && key && redirect ? enableBanking({ appId, key, redirect }) : undefined,
  models: { ...defaultModels, ...JSON.parse(models || '{}') },
}).listen(Number(port));
