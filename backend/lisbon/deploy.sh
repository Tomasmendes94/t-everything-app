#!/usr/bin/env bash
# Publishes the job. Needs T_PROJECT, and gcloud (or its path in GCLOUD) signed in with the owner's account. ../agent has to be published first.
#
#   ./deploy.sh           the job, without its schedule: try it with `gcloud run jobs execute t-lisbon --region europe-southwest1 --wait`
#   T_SCHEDULE=1 ./deploy.sh   the schedule too. It stays on when you deploy again without it.
#
# On Mondays at 8:00, and at 11:00 in case that failed. When the week is done already, main.mjs stops at once.
set -euo pipefail
cd "$(dirname "$0")"
: "${T_PROJECT:?}"
gcloud() { "${GCLOUD:-gcloud}" --project "$T_PROJECT" --quiet "$@"; }
name=t-lisbon
region=europe-southwest1
# Cloud Scheduler is not in Madrid.
schedule_region=europe-west1
identity=$name-job@$T_PROJECT.iam.gserviceaccount.com

gcloud services enable run.googleapis.com cloudbuild.googleapis.com artifactregistry.googleapis.com iam.googleapis.com \
  secretmanager.googleapis.com cloudscheduler.googleapis.com aiplatform.googleapis.com
# An identity of its own that can do four things: ask a model, use the database, send alerts, and start this job.
gcloud iam service-accounts describe "$identity" > /dev/null 2>&1 ||
  gcloud iam service-accounts create "$name-job"
for role in roles/datastore.user roles/aiplatform.user; do
  gcloud projects add-iam-policy-binding "$T_PROJECT" --member "serviceAccount:$identity" --role "$role" --condition None > /dev/null
done
gcloud secrets add-iam-policy-binding t-alert-key --member "serviceAccount:$identity" --role roles/secretmanager.secretAccessor > /dev/null
number=$(gcloud projects describe "$T_PROJECT" --format 'value(projectNumber)' | tr -d '\r')

# One at a time and never again by itself: job.mjs keeps count of what failed. The time limit is the one in main.mjs.
gcloud run jobs deploy "$name" --source . --region "$region" --service-account "$identity" \
  --set-env-vars "T_PROJECT=$T_PROJECT,T_AGENT_URL=https://t-agent-$number.$region.run.app" --set-secrets T_ALERT_KEY=t-alert-key:latest \
  --tasks 1 --max-retries 0 --task-timeout 20m --memory 512Mi --cpu 1

if [[ "${T_SCHEDULE:-}" == 1 ]]; then
  gcloud run jobs add-iam-policy-binding "$name" --region "$region" --member "serviceAccount:$identity" --role roles/run.invoker > /dev/null
  action=create
  gcloud scheduler jobs describe "$name" --location "$schedule_region" > /dev/null 2>&1 && action=update
  gcloud scheduler jobs "$action" http "$name" --location "$schedule_region" --schedule '0 8,11 * * 1' --time-zone Europe/Lisbon \
    --uri "https://run.googleapis.com/v2/projects/$T_PROJECT/locations/$region/jobs/$name:run" --http-method POST \
    --oauth-service-account-email "$identity" --max-retry-attempts 0
fi
