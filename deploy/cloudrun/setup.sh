#!/usr/bin/env bash
# Hidaa on Google Cloud, scale to zero: Cloud Run (API + portal) + Cloud SQL + HTTPS load balancer + Cloud Scheduler.
# Run in Google Cloud Shell from the repo root:  bash deploy/cloudrun/setup.sh
# Safe to re-run: existing resources are kept, images are rebuilt and redeployed.
# Full walkthrough: docs/deploy-cloud-run.md
set -euo pipefail

PROJECT_ID="${PROJECT_ID:-$(gcloud config get-value project 2>/dev/null)}"
REGION_ASKED="${REGION:-}"                      # empty = the region already in use, or me-central2 (Dammam) for a new setup
DOMAIN="${DOMAIN:-app.hidaaco.com}"
SITE_DOMAINS="${SITE_DOMAINS:-hidaaco.com,www.hidaaco.com}"  # home page hosts, served by the portal
DB_INSTANCE="${DB_INSTANCE:-hidaa-db}"
DB_TIER="${DB_TIER:-db-f1-micro}"
REPO="hidaa"
API="hidaa-api"
PORTAL="hidaa-portal"
SA="hidaa-run"

[ -n "$PROJECT_ID" ] || { echo "Set the project first: gcloud config set project <id>"; exit 1; }
if ! gcloud projects describe "$PROJECT_ID" >/dev/null 2>&1; then
  echo "Project '$PROJECT_ID' not found for $(gcloud config get-value account 2>/dev/null)."
  echo "Use the project ID (not the display name). Your projects:"
  gcloud projects list --format='table(projectId,name)'
  exit 1
fi
if [ "$(gcloud billing projects describe "$PROJECT_ID" --format='value(billingEnabled)' 2>/dev/null)" != "True" ]; then
  echo "Billing is not enabled on $PROJECT_ID. Link it:"
  echo "  gcloud billing accounts list"
  echo "  gcloud billing projects link $PROJECT_ID --billing-account=<ACCOUNT_ID>"
  exit 1
fi
# Re-running with another region would build a second copy of everything there, so follow the existing services.
EXISTING_REGION="$(gcloud run services list --project "$PROJECT_ID" --format=json 2>/dev/null | python3 -c '
import json, sys
try:
    items = json.load(sys.stdin)
except Exception:
    items = []
for s in items:
    m = s.get("metadata", {})
    if m.get("name") == "hidaa-api":
        print(m.get("labels", {}).get("cloud.googleapis.com/location", ""))
        break
' 2>/dev/null || true)"
if [ -n "$EXISTING_REGION" ]; then
  if [ -n "$REGION_ASKED" ] && [ "$REGION_ASKED" != "$EXISTING_REGION" ]; then
    echo "$API already runs in $EXISTING_REGION, but REGION=$REGION_ASKED was given."
    echo "Re-run without REGION to update it there. Moving regions is a separate migration (database, images, load balancer)."
    exit 1
  fi
  REGION="$EXISTING_REGION"
else
  REGION="${REGION_ASKED:-me-central2}"
fi
SCHEDULER_REGION="${SCHEDULER_REGION:-$REGION}" # if Cloud Scheduler is not offered in the region, use europe-west1
echo "Project $PROJECT_ID · region $REGION · domain $DOMAIN"
gcloud config set project "$PROJECT_ID" --quiet >/dev/null 2>&1
IMG="$REGION-docker.pkg.dev/$PROJECT_ID/$REPO"
SA_EMAIL="$SA@$PROJECT_ID.iam.gserviceaccount.com"

step() { printf '\n== %s\n' "$*"; }
# Whether a resource exists. Checked twice: a check that fails for a passing reason (a network blip in Cloud Shell)
# would otherwise send the script on to create it, and stop with "already exists".
exists() { "$@" >/dev/null 2>&1 || { sleep 3; "$@" >/dev/null 2>&1; }; }
rand() { openssl rand -hex "${1:-24}"; }

step "1/9 APIs"
gcloud services enable run.googleapis.com sqladmin.googleapis.com artifactregistry.googleapis.com \
  cloudbuild.googleapis.com secretmanager.googleapis.com cloudscheduler.googleapis.com compute.googleapis.com

step "2/9 Secrets (generated once; Gemini key asked once)"
secret() { # name value
  if exists gcloud secrets describe "$1"; then return; fi
  printf '%s' "$2" | gcloud secrets create "$1" --replication-policy=automatic --data-file=-
}
secret db-owner-password "$(rand 18)"
secret db-app-password "$(rand 18)"
secret jwt-secret "$(rand 32)"
secret token-enc-key "$(openssl rand -base64 32)"
secret jobs-token "$(rand 24)"
secret admin-token "$(rand 24)"
if ! exists gcloud secrets describe gemini-api-key; then
  read -rsp "Gemini API key (paid tier): " GEMINI; echo
  secret gemini-api-key "$GEMINI"
fi
get() { gcloud secrets versions access latest --secret="$1"; }

step "3/9 Service account"
exists gcloud iam service-accounts describe "$SA_EMAIL" || gcloud iam service-accounts create "$SA" --display-name="Hidaa Cloud Run"
for role in roles/cloudsql.client roles/secretmanager.secretAccessor; do
  gcloud projects add-iam-policy-binding "$PROJECT_ID" --member="serviceAccount:$SA_EMAIL" --role="$role" --condition=None >/dev/null
done

step "4/9 Cloud SQL (PostgreSQL 16, takes ~10 minutes the first time)"
# Right after the SQL Admin API is enabled, Cloud SQL can answer "project not found" for a few minutes.
sql_ready=""
for i in 1 2 3 4 5 6 7 8 9 10; do
  if gcloud sql instances list --limit=1 >/dev/null 2>&1; then sql_ready=1; break; fi
  echo "  Cloud SQL API not ready yet, waiting 30s ($i/10)…"; sleep 30
done
[ -n "$sql_ready" ] || { echo "Cloud SQL API still not ready. Wait a few minutes and re-run."; exit 1; }
if ! exists gcloud sql instances describe "$DB_INSTANCE"; then
  gcloud sql instances create "$DB_INSTANCE" --database-version=POSTGRES_16 --edition=ENTERPRISE --tier="$DB_TIER" \
    --region="$REGION" --storage-size=10 --storage-auto-increase --availability-type=zonal \
    --backup-start-time=23:00 --enable-point-in-time-recovery --retained-backups-count=14
fi
exists gcloud sql databases describe waslah --instance="$DB_INSTANCE" || gcloud sql databases create waslah --instance="$DB_INSTANCE"
if ! gcloud sql users list --instance="$DB_INSTANCE" --format='value(name)' | grep -qx waslah; then
  gcloud sql users create waslah --instance="$DB_INSTANCE" --password="$(get db-owner-password)"
fi
CONN="$(gcloud sql instances describe "$DB_INSTANCE" --format='value(connectionName)')"
JDBC="jdbc:postgresql:///waslah?cloudSqlInstance=$CONN&socketFactory=com.google.cloud.sql.postgres.SocketFactory"

step "5/9 Build images (Cloud Build; a part that did not change is not built again)"
exists gcloud artifacts repositories describe "$REPO" --location="$REGION" || \
  gcloud artifacts repositories create "$REPO" --repository-format=docker --location="$REGION"
# An image is named after the content of its folder, so the same content is the same image. Uncommitted changes always build.
tag_of() {
  local tree
  if tree="$(git rev-parse "HEAD:$1" 2>/dev/null)" && [ -z "$(git status --porcelain -- "$1" ':!*.tsbuildinfo')" ]; then
    echo "${tree:0:12}"
  else
    date +%s
  fi
}
build() { # folder, image
  if exists gcloud artifacts docker images describe "$2"; then echo "$1: unchanged, using the image already built"; return; fi
  echo "$1: building"
  if gcloud builds submit "$1" --tag "$2" >"$LOGS/$1.log" 2>&1; then echo "$1: built"; else echo "$1: FAILED"; tail -40 "$LOGS/$1.log"; return 1; fi
}
API_IMG="$IMG/api:$(tag_of backend)"
PORTAL_IMG="$IMG/portal:$(tag_of portal)"
LOGS="$(mktemp -d)"
build backend "$API_IMG" & api_build=$!
build portal "$PORTAL_IMG" & portal_build=$!
failed=0
wait "$api_build" || failed=1
wait "$portal_build" || failed=1
[ "$failed" = 0 ] || { echo "Nothing was deployed."; exit 1; }

step "6/9 Deploy API and portal (min instances 0 = scale to zero)"
# CPU stays allocated while an instance is up so agent replies finish after the webhook is acknowledged;
# the instance still shuts down after ~15 idle minutes. One instance until locks move out of memory.
if exists gcloud run services describe "$API" --region "$REGION"; then
  # Already configured: only roll out the new image, so settings changed later (Meta, Moyasar, mail) are kept.
  gcloud run services update "$API" --region "$REGION" --image "$API_IMG"
else
gcloud run deploy "$API" --image "$API_IMG" --region "$REGION" --service-account "$SA_EMAIL" \
  --add-cloudsql-instances "$CONN" --allow-unauthenticated --ingress internal-and-cloud-load-balancing \
  --min-instances 0 --max-instances 1 --no-cpu-throttling --cpu-boost --cpu 1 --memory 1Gi --timeout 300 \
  --set-env-vars "^|^DB_URL=$JDBC|DB_APP_USER=waslah_app|DB_OWNER_USER=waslah|COOKIE_SECURE=true|DEV_TOOLS=false|JOBS_SCHEDULER=external|WA_MODE=${WA_MODE:-mock}|BILLING_PROVIDER=${BILLING_PROVIDER:-mock}|PORTAL_BASE_URL=https://$DOMAIN|API_BASE_URL=https://$DOMAIN|SUPPORT_FORWARD_TO=support@hidaaco.com|SUPPORT_FROM=no-reply@hidaaco.com|SENTRY_ENVIRONMENT=production" \
  --set-secrets "DB_APP_PASSWORD=db-app-password:latest,DB_OWNER_PASSWORD=db-owner-password:latest,JWT_SECRET=jwt-secret:latest,TOKEN_ENC_KEY=token-enc-key:latest,JOBS_TOKEN=jobs-token:latest,ADMIN_TOKEN=admin-token:latest,GEMINI_API_KEY=gemini-api-key:latest"
fi
if exists gcloud run services describe "$PORTAL" --region "$REGION"; then
  gcloud run services update "$PORTAL" --region "$REGION" --image "$PORTAL_IMG" --update-env-vars "API_ORIGIN=https://$DOMAIN"
else
  gcloud run deploy "$PORTAL" --image "$PORTAL_IMG" --region "$REGION" --service-account "$SA_EMAIL" \
  --allow-unauthenticated --ingress internal-and-cloud-load-balancing --port 3000 \
  --min-instances 0 --max-instances 3 --cpu 1 --memory 512Mi --set-env-vars "API_ORIGIN=https://$DOMAIN"
fi

step "7/9 HTTPS load balancer for $DOMAIN"
exists gcloud compute addresses describe hidaa-ip --global || gcloud compute addresses create hidaa-ip --global
for s in api portal; do
  svc="hidaa-$s"
  exists gcloud compute network-endpoint-groups describe "$svc-neg" --region="$REGION" || \
    gcloud compute network-endpoint-groups create "$svc-neg" --region="$REGION" --network-endpoint-type=serverless --cloud-run-service="$svc"
  if ! exists gcloud compute backend-services describe "$svc-be" --global; then
    gcloud compute backend-services create "$svc-be" --global --load-balancing-scheme=EXTERNAL_MANAGED
    gcloud compute backend-services add-backend "$svc-be" --global --network-endpoint-group="$svc-neg" --network-endpoint-group-region="$REGION"
  fi
done
if ! exists gcloud compute url-maps describe hidaa-lb --global; then
  gcloud compute url-maps create hidaa-lb --global --default-service=hidaa-portal-be
  gcloud compute url-maps add-path-matcher hidaa-lb --global --path-matcher-name=routes \
    --default-service=hidaa-portal-be --new-hosts="$DOMAIN" \
    --backend-service-path-rules="/api/*=hidaa-api-be,/webhooks/*=hidaa-api-be,/admin/*=hidaa-api-be,/internal/*=hidaa-api-be"
fi
exists gcloud compute ssl-certificates describe hidaa-cert --global || \
  gcloud compute ssl-certificates create hidaa-cert --global --domains="$DOMAIN"
exists gcloud compute target-https-proxies describe hidaa-https --global || \
  gcloud compute target-https-proxies create hidaa-https --url-map=hidaa-lb --ssl-certificates=hidaa-cert --global
exists gcloud compute forwarding-rules describe hidaa-443 --global || \
  gcloud compute forwarding-rules create hidaa-443 --global --load-balancing-scheme=EXTERNAL_MANAGED \
    --address=hidaa-ip --target-https-proxy=hidaa-https --ports=443
# IPv6 as well: on IPv6-only networks (common on Saudi mobile) a site with only an IPv4 address is reached
# through the carrier's NAT64, which can time out. A real AAAA record avoids that.
exists gcloud compute addresses describe hidaa-ip6 --global || gcloud compute addresses create hidaa-ip6 --global --ip-version=IPV6
exists gcloud compute forwarding-rules describe hidaa-443-v6 --global || \
  gcloud compute forwarding-rules create hidaa-443-v6 --global --load-balancing-scheme=EXTERNAL_MANAGED \
    --address=hidaa-ip6 --target-https-proxy=hidaa-https --ports=443
# The marketing site (hidaaco.com, www) is the portal's home page, through the same rules and a second certificate.
if [ -n "$SITE_DOMAINS" ]; then
  exists gcloud compute ssl-certificates describe hidaa-site-cert --global || \
    gcloud compute ssl-certificates create hidaa-site-cert --global --domains="$SITE_DOMAINS"
  gcloud compute target-https-proxies update hidaa-https --global --ssl-certificates=hidaa-cert,hidaa-site-cert >/dev/null
  if ! gcloud compute url-maps describe hidaa-lb --global --format=json | grep -q "\"${SITE_DOMAINS%%,*}\""; then
    gcloud compute url-maps add-host-rule hidaa-lb --global --hosts="$SITE_DOMAINS" --path-matcher-name=routes
  fi
fi
# http:// -> https://
if ! exists gcloud compute url-maps describe hidaa-redirect --global; then
  gcloud compute url-maps import hidaa-redirect --global --quiet --source /dev/stdin <<YAML
name: hidaa-redirect
defaultUrlRedirect:
  httpsRedirect: true
  redirectResponseCode: MOVED_PERMANENTLY_DEFAULT
YAML
fi
exists gcloud compute target-http-proxies describe hidaa-http --global || \
  gcloud compute target-http-proxies create hidaa-http --url-map=hidaa-redirect --global
exists gcloud compute forwarding-rules describe hidaa-80 --global || \
  gcloud compute forwarding-rules create hidaa-80 --global --load-balancing-scheme=EXTERNAL_MANAGED \
    --address=hidaa-ip --target-http-proxy=hidaa-http --ports=80
exists gcloud compute forwarding-rules describe hidaa-80-v6 --global || \
  gcloud compute forwarding-rules create hidaa-80-v6 --global --load-balancing-scheme=EXTERNAL_MANAGED \
    --address=hidaa-ip6 --target-http-proxy=hidaa-http --ports=80
IP="$(gcloud compute addresses describe hidaa-ip --global --format='value(address)')"
IP6="$(gcloud compute addresses describe hidaa-ip6 --global --format='value(address)')"

step "8/9 Cloud Scheduler jobs (Asia/Riyadh)"
JOB_TOKEN="$(get jobs-token)"
job() { # name schedule
  local args=(--location="$SCHEDULER_REGION" --schedule="$2" --time-zone="Asia/Riyadh" --http-method=POST
    --uri="https://$DOMAIN/internal/jobs/$1" --update-headers="X-Job-Token=$JOB_TOKEN" --attempt-deadline=300s)
  if exists gcloud scheduler jobs describe "hidaa-$1" --location="$SCHEDULER_REGION"; then
    gcloud scheduler jobs update http "hidaa-$1" "${args[@]}" >/dev/null
  else
    gcloud scheduler jobs create http "hidaa-$1" "${args[@]/--update-headers/--headers}" >/dev/null
  fi
  echo "  hidaa-$1  $2"
}
job bookings "*/5 * * * *"
job support-retry "*/10 * * * *"
job daily-report "0 * * * *"
job retention "30 3 * * *"
job license-guard "0 6 * * *"
job billing "0 7 * * *"
job templates "20 */3 * * *"

step "9/9 Done"
cat <<EOF

Load balancer IP: $IP

Now, at your domain registrar, add:   A      app   $IP
                                     A      @     $IP   (hidaaco.com home page)
                                     A      www   $IP
                                     AAAA   app   $IP6
                                     AAAA   @     $IP6
                                     AAAA   www   $IP6
The HTTPS certificate is issued automatically 15-60 minutes after the record is visible.
Check:  gcloud compute ssl-certificates describe hidaa-cert --global --format='value(managed.status)'
Then open https://$DOMAIN/signup

Admin console: https://$DOMAIN/ops  (key:  gcloud secrets versions access latest --secret=admin-token)
Uptime and error alerts by email:  bash deploy/cloudrun/monitoring.sh
EOF
