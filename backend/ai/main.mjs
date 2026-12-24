// The real thing, on Cloud Run. Settings: T_PROJECT, T_OWNER_EMAIL and, to change a model, T_MODELS.
import { ownerCheck } from './auth.mjs';
import { aiServer } from './server.mjs';
import { defaultModels } from './tasks.mjs';
import { serviceAccountToken, vertex } from './vertex.mjs';

const { T_PROJECT: project, T_OWNER_EMAIL: owner, T_MODELS: models, PORT: port = '8080' } = process.env;

aiServer({
  isOwner: ownerCheck({ project, owner }),
  providers: { vertex: vertex({ project, accessToken: serviceAccountToken() }) },
  models: { ...defaultModels, ...JSON.parse(models || '{}') },
}).listen(Number(port));
