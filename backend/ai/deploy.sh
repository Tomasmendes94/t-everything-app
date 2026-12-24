#!/usr/bin/env bash
# Publishes the AI function. Needs T_PROJECT and T_OWNER_EMAIL, and gcloud (or its path in GCLOUD) signed in
# with the owner's account.
#
# Anyone can reach the address, because T has no Google Cloud identity; auth.mjs decides who gets an answer.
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

gcloud run deploy t-ai --source . --region europe-southwest1 --service-account "$identity" --allow-unauthenticated \
  --set-env-vars "T_PROJECT=$T_PROJECT,T_OWNER_EMAIL=$T_OWNER_EMAIL" \
  --max-instances 1 --concurrency 10 --memory 256Mi --cpu 1 --timeout 90
