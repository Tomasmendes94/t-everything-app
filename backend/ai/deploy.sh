#!/usr/bin/env bash
# Publishes the AI function. Needs T_PROJECT and T_OWNER_EMAIL, and gcloud (or its path in GCLOUD) signed in
# with the owner's account.
#
# Anyone can reach the address, because T has no Google Cloud identity; auth.mjs decides who gets an answer.
# With T_BANK_APP_ID set (the Enable Banking application), the bank connection goes on too. Its private key is
# the secret t-bank-key; the first time, set T_BANK_KEY_FILE to the key file, kept outside this repo.
#
# At most one instance runs, so that not even a flood of refused calls costs much.
set -euo pipefail
cd "$(dirname "$0")"
: "${T_PROJECT:?}" "${T_OWNER_EMAIL:?}"
gcloud() { "${GCLOUD:-gcloud}" --project "$T_PROJECT" --account "$T_OWNER_EMAIL" --quiet "$@"; }
identity=t-ai-function@$T_PROJECT.iam.gserviceaccount.com

gcloud services enable run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com iam.googleapis.com
# An identity of its own that can do one thing: ask a model.
gcloud iam service-accounts describe "$identity" > /dev/null 2>&1 ||
  gcloud iam service-accounts create t-ai-function
gcloud projects add-iam-policy-binding "$T_PROJECT" --member "serviceAccount:$identity" --role roles/aiplatform.user \
  --condition None > /dev/null

settings="T_PROJECT=$T_PROJECT,T_OWNER_EMAIL=$T_OWNER_EMAIL"
bank=()
if [[ -n "${T_BANK_APP_ID:-}" ]]; then
  gcloud services enable secretmanager.googleapis.com
  gcloud secrets describe t-bank-key > /dev/null 2>&1 ||
    gcloud secrets create t-bank-key --data-file "${T_BANK_KEY_FILE:?the key file, to create the secret t-bank-key}"
  gcloud secrets add-iam-policy-binding t-bank-key --member "serviceAccount:$identity" \
    --role roles/secretmanager.secretAccessor > /dev/null
  # The address Cloud Run gives the service, the same one the app uses. The bank sends the browser back to it.
  number=$(gcloud projects describe "$T_PROJECT" --format 'value(projectNumber)')
  settings+=",T_BANK_APP_ID=$T_BANK_APP_ID,T_BANK_REDIRECT=https://t-ai-$number.europe-southwest1.run.app/bank/return"
  bank=(--set-secrets "T_BANK_KEY=t-bank-key:latest")
fi

gcloud run deploy t-ai --source . --region europe-southwest1 --service-account "$identity" --allow-unauthenticated \
  --set-env-vars "$settings" ${bank[@]+"${bank[@]}"} \
  --max-instances 1 --concurrency 10 --memory 256Mi --cpu 1 --timeout 90
