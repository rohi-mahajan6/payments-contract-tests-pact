#!/usr/bin/env bash
# Full contract flow against the broker in docker compose:
#   consumer pact tests -> publish pact -> provider verification -> can-i-deploy
# Exits non-zero if can-i-deploy says payments-service must not be deployed.
set -euo pipefail

cd "$(dirname "$0")/.."
# Git Bash on Windows rewrites args like /pacts into Windows paths; turn that off.
export MSYS_NO_PATHCONV=1

BRANCH="${GIT_BRANCH:-$(git rev-parse --abbrev-ref HEAD)}"
VERSION="${GIT_SHA:-$(git rev-parse HEAD)}"
# The broker refuses a changed pact under an existing version, so uncommitted work gets its own version.
if [ -z "${GIT_SHA:-}" ] && [ -n "$(git status --porcelain)" ]; then
  VERSION="${VERSION}-dirty-$(date +%s)"
fi
BROKER_URL="http://localhost:${BROKER_PORT:-9292}"

echo "== branch=$BRANCH version=$VERSION broker=$BROKER_URL"

echo "== start broker and databases"
docker compose up -d --wait

echo "== consumer pact tests (checkout-service)"
./mvnw -B -ntp -pl checkout-service test -Dtest.groups=pact

echo "== publish pact"
docker compose run --rm pact-cli broker publish /pacts \
  --consumer-app-version "$VERSION" --branch "$BRANCH" --tag "$BRANCH"

echo "== provider verification (payments-service)"
# Don't stop here on failure: the results are published either way and can-i-deploy makes the call.
verify_status=0
./mvnw -B -ntp -pl payments-service test -Dtest.groups=pact \
  -Dpactbroker.url="$BROKER_URL" \
  -Dpact.provider.version="$VERSION" \
  -Dpact.provider.branch="$BRANCH" \
  -Dpactbroker.providerBranch="$BRANCH" \
  -Dpact.verifier.publishResults=true || verify_status=$?

echo "== can-i-deploy payments-service"
docker compose run --rm pact-cli broker can-i-deploy \
  --pacticipant payments-service --version "$VERSION" \
  --pacticipant checkout-service --branch "$BRANCH"

exit "$verify_status"
