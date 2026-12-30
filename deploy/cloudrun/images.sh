# What setup.sh and release.sh share. Run from the repo root.

# Whether a resource exists. Checked twice: a check that fails for a passing reason (a network blip in Cloud Shell)
# would otherwise send the script on to create it, and stop with "already exists".
exists() { "$@" >/dev/null 2>&1 || { sleep 3; "$@" >/dev/null 2>&1; }; }

# Where hidaa-api runs; empty when it does not yet.
service_region() {
  gcloud run services list --project "$PROJECT_ID" --format=json 2>/dev/null | python3 -c '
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
' 2>/dev/null || true
}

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
  local started=$SECONDS log="$LOGS/$1.log"
  if exists gcloud artifacts docker images describe "$2"; then echo "$1: unchanged, using the image already built"; return; fi
  echo "$1: building (usually a few minutes; the first time is the longest)"
  if gcloud builds submit "$1" --config deploy/cloudrun/build.yaml --substitutions "_IMAGE=$2,_CACHE=${2%:*}:cache" >"$log" 2>&1; then
    echo "$1: built in $((SECONDS - started))s"; return
  fi
  # The plain way, in case what failed was keeping the layers and not the code.
  echo "$1: trying once more without the saved layers"
  if gcloud builds submit "$1" --tag "$2" >"$log" 2>&1; then echo "$1: built in $((SECONDS - started))s"; else echo "$1: FAILED"; tail -40 "$log"; return 1; fi
}

# Needs $IMG. Builds what changed, both at once, and says every half minute that it is still going. Sets API_IMG and PORTAL_IMG.
build_images() {
  local api portal ticker failed=0
  API_IMG="$IMG/api:$(tag_of backend)"
  PORTAL_IMG="$IMG/portal:$(tag_of portal)"
  LOGS="$(mktemp -d)"
  build backend "$API_IMG" & api=$!
  build portal "$PORTAL_IMG" & portal=$!
  ( t=0; while sleep 30; do t=$((t + 30)); echo "  still building, ${t}s"; done ) & ticker=$!
  wait "$api" || failed=1
  wait "$portal" || failed=1
  kill "$ticker" 2>/dev/null; wait "$ticker" 2>/dev/null || true
  [ "$failed" = 0 ] || { echo "Nothing was deployed."; return 1; }
}
