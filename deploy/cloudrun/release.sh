#!/usr/bin/env bash
# A new version of Hidaa on what setup.sh already made: builds what changed and rolls it out. Nothing else is touched.
# Run in Google Cloud Shell from the repo root:  bash deploy/cloudrun/release.sh
set -euo pipefail

PROJECT_ID="${PROJECT_ID:-$(gcloud config get-value project 2>/dev/null)}"
[ -n "$PROJECT_ID" ] || { echo "Set the project first: gcloud config set project <id>"; exit 1; }
export CLOUDSDK_CORE_PROJECT="$PROJECT_ID"
. deploy/cloudrun/images.sh
REGION="$(service_region)"
[ -n "$REGION" ] || { echo "hidaa-api is not in $PROJECT_ID. The first time: bash deploy/cloudrun/setup.sh"; exit 1; }
IMG="$REGION-docker.pkg.dev/$PROJECT_ID/hidaa"

echo "$(git log -1 --format='%h %s'), to $PROJECT_ID in $REGION"
build_images
# The API first: it changes the database, and the portal uses what is new in it.
gcloud run services update hidaa-api --region "$REGION" --image "$API_IMG" --quiet
gcloud run services update hidaa-portal --region "$REGION" --image "$PORTAL_IMG" --quiet
echo "Live after ${SECONDS}s"
