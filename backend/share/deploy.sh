#!/usr/bin/env bash
# Publishes the QR page. Needs T_PROJECT and T_OWNER_EMAIL, and gcloud (or its path in GCLOUD) signed in with the owner's account.
#
# Anyone can open the page; server.mjs decides who may leave a login. It stops when nobody calls. Never more than one instance: what T leaves is only in
# the memory of the instance that T reached, and the page has to ask that one. While a new version comes up there are two for a moment: a login sent just
# then can fail.
set -euo pipefail
cd "$(dirname "$0")"
: "${T_PROJECT:?}" "${T_OWNER_EMAIL:?}"
gcloud() { command "${GCLOUD:-gcloud}" --project "$T_PROJECT" --account "$T_OWNER_EMAIL" --quiet "$@"; }
identity=t-share-function@$T_PROJECT.iam.gserviceaccount.com

gcloud services enable run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com iam.googleapis.com logging.googleapis.com
# An identity of its own that can do one thing in the project: read its key.
gcloud iam service-accounts describe "$identity" > /dev/null 2>&1 ||
  gcloud iam service-accounts create t-share-function

# Cloud Run writes down each request itself, with the network address of the PC. Not for this service.
gcloud logging sinks describe _Default --format 'value(exclusions[].name)' | grep -qE '(^|;)t-share-requests(;|$)' ||
  gcloud logging sinks update _Default --add-exclusion \
    'name=t-share-requests,filter=resource.type="cloud_run_revision" AND resource.labels.service_name="t-share" AND httpRequest.requestMethod:*' > /dev/null

# The key that lets T leave a login, made the first time. The service gets it from Secret Manager, T from a document that only the owner can read.
gcloud services enable secretmanager.googleapis.com
gcloud secrets describe t-share-key > /dev/null 2>&1 || openssl rand -hex 32 | tr -d '\r\n' | gcloud secrets create t-share-key --data-file -
gcloud secrets add-iam-policy-binding t-share-key --member "serviceAccount:$identity" --role roles/secretmanager.secretAccessor > /dev/null
KEY=$(gcloud secrets versions access latest --secret t-share-key)
TOKEN=$(gcloud auth print-access-token)
[[ $KEY =~ ^[0-9a-f]{64}$ ]]
KEY=$KEY TOKEN=$TOKEN node --input-type=module -e '
  const { KEY, TOKEN, T_PROJECT } = process.env;
  const answer = await fetch(`https://firestore.googleapis.com/v1/projects/${T_PROJECT}/databases/(default)/documents/modules/passwords/services/share`, {
    method: "PATCH",
    headers: { authorization: `Bearer ${TOKEN}`, "x-goog-user-project": T_PROJECT, "content-type": "application/json" },
    body: JSON.stringify({ fields: { key: { stringValue: KEY } } }),
  });
  if (!answer.ok) throw new Error(`Firestore answered ${answer.status}`);
'

gcloud run deploy t-share --source . --region europe-southwest1 --service-account "$identity" --allow-unauthenticated \
  --set-secrets T_SHARE_KEY=t-share-key:latest \
  --min-instances 0 --max-instances 1 --concurrency 80 --memory 256Mi --cpu 1 --timeout 30
