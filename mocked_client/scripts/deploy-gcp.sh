#!/usr/bin/env bash
# AI-assisted.
# Builds the restaurant client image and deploys two tagged copies to Cloud Run in two regions.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
# shellcheck source=use-jdk21.sh
source "$(dirname "$0")/use-jdk21.sh"

PROJECT="${PROJECT:-cvnstack}"
REGISTRY_REGION="${REGISTRY_REGION:-us-central1}"
IMAGE="${REGISTRY_REGION}-docker.pkg.dev/${PROJECT}/cvnstack/mocked-client:$(date +%Y%m%d%H%M%S)"
SERVICE_URL="${SERVICE_URL:-https://cvnstack-service-xgl4tzechq-uc.a.run.app}"

cd "${ROOT}"
mvn -q -DskipTests package
gcloud auth configure-docker "${REGISTRY_REGION}-docker.pkg.dev" --quiet
docker build --platform linux/amd64 -t "${IMAGE}" .
docker push "${IMAGE}"

# name | label | region | instance id
deploy() {
  local name="$1" label="$2" region="$3" id="$4"
  gcloud run deploy "${name}" \
    --project "${PROJECT}" --region "${region}" --image "${IMAGE}" \
    --allow-unauthenticated --min-instances 1 --max-instances 1 \
    --memory 512Mi --cpu 1 \
    --set-env-vars "^@^CLIENT_LABEL=${label}@CLIENT_LOCATION=GCP Cloud Run ${region} (${name})@CLIENT_INSTANCE_ID=${id}@UPSTREAM_URL=${SERVICE_URL}@LOCK_UPSTREAM=true" \
    --quiet
  gcloud run services describe "${name}" --project "${PROJECT}" --region "${region}" \
    --format 'value(status.url)'
}

deploy cvnstack-client-a "Client A" us-central1 gcp-client-a
deploy cvnstack-client-b "Client B" us-east1 gcp-client-b
