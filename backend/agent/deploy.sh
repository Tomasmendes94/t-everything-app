#!/usr/bin/env bash
# Publishes the agent service. Needs T_PROJECT and T_OWNER_EMAIL, and gcloud (or its path in GCLOUD) signed in
# with the owner's account. README.md says how to give an agent its key.
#
# Anyone can reach the address; server.mjs decides who gets an answer. It stops when nobody calls. At most one
# instance runs, so that not even a flood of refused calls costs much.
#
# Reading T's data is off until you deploy with T_READ=1, and off again after a deploy without it. T_CODES=1 is the same
# for login codes. Those need the one instance too: the phone has to answer the instance that asked.
set -euo pipefail
cd "$(dirname "$0")"
: "${T_PROJECT:?}" "${T_OWNER_EMAIL:?}"
gcloud() { "${GCLOUD:-gcloud}" --project "$T_PROJECT" --account "$T_OWNER_EMAIL" --quiet "$@"; }
identity=t-agent-function@$T_PROJECT.iam.gserviceaccount.com

gcloud services enable run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com iam.googleapis.com \
  secretmanager.googleapis.com fcm.googleapis.com
# An identity of its own that can do two things: use the database and send push messages.
gcloud iam service-accounts describe "$identity" > /dev/null 2>&1 ||
  gcloud iam service-accounts create t-agent-function
for role in roles/datastore.user roles/firebasecloudmessaging.admin; do
  gcloud projects add-iam-policy-binding "$T_PROJECT" --member "serviceAccount:$identity" --role "$role" --condition None > /dev/null
done

# Makes a key the first time. It goes straight to Secret Manager and is not shown.
secret() {
  gcloud secrets describe "$1" > /dev/null 2>&1 || openssl rand -hex 32 | tr -d '\r\n' | gcloud secrets create "$1" --data-file -
  gcloud secrets add-iam-policy-binding "$1" --member "serviceAccount:$identity" --role roles/secretmanager.secretAccessor > /dev/null
}
secret t-alert-key
secrets=T_ALERT_KEY=t-alert-key:latest
if [[ "${T_READ:-}" == 1 ]]; then
  secret t-read-key
  secrets+=,T_READ_KEY=t-read-key:latest
fi
if [[ "${T_CODES:-}" == 1 ]]; then
  secret t-code-key
  secrets+=,T_CODE_KEY=t-code-key:latest
fi

gcloud run deploy t-agent --source . --region europe-southwest1 --service-account "$identity" --allow-unauthenticated \
  --set-env-vars "T_PROJECT=$T_PROJECT" --set-secrets "$secrets" \
  --min-instances 0 --max-instances 1 --concurrency 10 --memory 256Mi --cpu 1 --timeout 60
