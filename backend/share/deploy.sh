#!/usr/bin/env bash
# Publishes the QR page. Needs T_PROJECT and T_OWNER_EMAIL, and gcloud (or its path in GCLOUD) signed in with the owner's account.
#
# Anyone can open the page; server.mjs decides who may leave a login. It stops when nobody calls. Never more than one instance: what T leaves is only in
# the memory of the instance that T reached, and the page has to ask that one. While a new version comes up there are two for a moment: a login sent just
# then can fail.
set -euo pipefail
cd "$(dirname "$0")"
: "${T_PROJECT:?}" "${T_OWNER_EMAIL:?}"
gcloud() { "${GCLOUD:-gcloud}" --project "$T_PROJECT" --account "$T_OWNER_EMAIL" --quiet "$@"; }
identity=t-share-function@$T_PROJECT.iam.gserviceaccount.com

gcloud services enable run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com iam.googleapis.com logging.googleapis.com
# An identity of its own, without any role: it can do nothing in the project.
gcloud iam service-accounts describe "$identity" > /dev/null 2>&1 ||
  gcloud iam service-accounts create t-share-function

# Cloud Run writes down each request itself, with the network address of the PC. Not for this service.
gcloud logging sinks describe _Default --format 'value(exclusions[].name)' | grep -qE '(^|;)t-share-requests(;|$)' ||
  gcloud logging sinks update _Default --add-exclusion \
    'name=t-share-requests,filter=resource.type="cloud_run_revision" AND resource.labels.service_name="t-share" AND httpRequest.requestMethod:*' > /dev/null

gcloud run deploy t-share --source . --region europe-southwest1 --service-account "$identity" --allow-unauthenticated \
  --set-env-vars "T_PROJECT=$T_PROJECT,T_OWNER_EMAIL=$T_OWNER_EMAIL" \
  --min-instances 0 --max-instances 1 --concurrency 80 --memory 256Mi --cpu 1 --timeout 30
