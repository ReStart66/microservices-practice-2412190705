#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [[ -f .env ]]; then
  set -a
  # shellcheck disable=SC1091
  source <(sed 's/\r$//' .env)
  set +a
fi

BASE_URL="${GATEWAY_URL:-http://localhost:8080}"
: "${DEMO_ADMIN_PASSWORD:?DEMO_ADMIN_PASSWORD is required (set it in .env or the environment)}"
: "${DEMO_ADVISOR_PASSWORD:?DEMO_ADVISOR_PASSWORD is required (set it in .env or the environment)}"

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

fail() {
  echo "FAIL: $*" >&2
  exit 1
}

request() {
  local method="$1"
  local path="$2"
  local output="$3"
  local token="${4:-}"
  local body="${5:-}"
  local args=(-sS --max-time 15 -o "$output" -w '%{http_code}' -X "$method" "$BASE_URL$path")
  if [[ -n "$token" ]]; then
    args+=(-H "Authorization: Bearer $token")
  fi
  if [[ -n "$body" ]]; then
    args+=(-H 'Content-Type: application/json' -d "$body")
  fi
  curl "${args[@]}"
}

extract_id() {
  sed -n 's/.*"id":"\([^"]*\)".*/\1/p' "$1" | head -n 1
}

expect_status() {
  local expected="$1"
  local actual="$2"
  local label="$3"
  if [[ "$actual" != "$expected" ]]; then
    cat "$TMP_DIR/last-response.json" 2>/dev/null || true
    fail "$label expected $expected, got $actual"
  fi
  echo "PASS: $label -> $actual" >&2
}

login() {
  local username="$1"
  local password="$2"
  local output="$3"
  local body
  body=$(printf '{"username":"%s","password":"%s"}' "$username" "$password")
  local status
  status=$(request POST /api/auth/login "$output" "" "$body")
  expect_status 200 "$status" "$username login"
  local token
  token=$(sed -n 's/.*"token":"\([^"]*\)".*/\1/p' "$output" | head -n 1)
  [[ -n "$token" ]] || fail "token not found for $username"
  printf '%s' "$token"
}

echo '=== public and unauthenticated checks ==='
status=$(request GET /api/health "$TMP_DIR/health.json")
expect_status 200 "$status" 'gateway health without token'
grep -q '"status":"UP"' "$TMP_DIR/health.json" || fail 'gateway health is not UP'

status=$(request GET /api/vehicles "$TMP_DIR/no-token.json")
expect_status 401 "$status" 'protected business API without token'
grep -q '"error":"missing_token"' "$TMP_DIR/no-token.json" || fail '401 response is not clear'

status=$(curl -sS --max-time 15 -o "$TMP_DIR/forged.json" -w '%{http_code}' \
  -H 'X-User-Role: ADMIN' -H 'X-Username: attacker' "$BASE_URL/api/vehicles")
expect_status 401 "$status" 'forged identity headers without JWT'

echo '=== login and role checks ==='
admin_token=$(login admin "$DEMO_ADMIN_PASSWORD" "$TMP_DIR/admin-login.json")
advisor_token=$(login advisor "$DEMO_ADVISOR_PASSWORD" "$TMP_DIR/advisor-login.json")
grep -q '"role":"ADMIN"' "$TMP_DIR/admin-login.json" || fail 'admin role missing'
grep -q '"role":"SERVICE_ADVISOR"' "$TMP_DIR/advisor-login.json" || fail 'advisor role missing'

status=$(request GET /api/vehicles "$TMP_DIR/admin-vehicles.json" "$admin_token")
expect_status 200 "$status" 'admin reads protected vehicle API'

status=$(request GET /api/work-orders "$TMP_DIR/advisor-orders.json" "$advisor_token")
expect_status 200 "$status" 'advisor reads protected work-order API'

status=$(request GET /api/users/me "$TMP_DIR/advisor-me.json" "$advisor_token")
expect_status 200 "$status" 'gateway-injected user identity'
grep -q '"username":"advisor"' "$TMP_DIR/advisor-me.json" || fail 'verified username was not forwarded'
grep -q '"role":"SERVICE_ADVISOR"' "$TMP_DIR/advisor-me.json" || fail 'verified role was not forwarded'
status=$(request GET /api/users "$TMP_DIR/advisor-users.json" "$advisor_token")
expect_status 403 "$status" 'advisor cannot list accounts'

status=$(request GET /api/users "$TMP_DIR/admin-users.json" "$admin_token")
expect_status 200 "$status" 'admin lists accounts'

status=$(request GET /api/users/me "$TMP_DIR/admin-me.json" "$admin_token")
expect_status 200 "$status" 'admin reads own identity'
admin_id=$(sed -n 's/.*"id":"\([0-9]*\)".*/\1/p' "$TMP_DIR/admin-me.json" | head -n 1)
[ -n "$admin_id" ] || fail 'admin id not found'

status=$(request PATCH "/api/users/$admin_id/disable" "$TMP_DIR/self-disable.json" "$admin_token")
expect_status 409 "$status" 'admin cannot disable own account'

suffix=$(date +%s)
vehicle_body=$(printf '{"ownerName":"Auth Tester","plateNumber":"AUTH-%s","brand":"Volkswagen","model":"Magotan","mileage":32000}' "$suffix")


status=$(curl -sS --max-time 15 -o "$TMP_DIR/advisor-forbidden.json" -w '%{http_code}' \
  -X POST "$BASE_URL/api/vehicles" \
  -H "Authorization: Bearer $advisor_token" \
  -H 'X-User-Role: ADMIN' -H 'X-Username: attacker' \
  -H 'Content-Type: application/json' -d "$vehicle_body")
expect_status 403 "$status" 'advisor cannot create vehicle (forged admin header ignored)'
grep -q '"error":"forbidden"' "$TMP_DIR/advisor-forbidden.json" || fail '403 response is not clear'

status=$(request POST /api/vehicles "$TMP_DIR/admin-created.json" "$admin_token" "$vehicle_body")
expect_status 201 "$status" 'admin creates vehicle'
vehicle_id=$(extract_id "$TMP_DIR/admin-created.json")
[ -n "$vehicle_id" ] || fail 'created vehicle id not found'

status=$(request DELETE "/api/vehicles/$vehicle_id" "$TMP_DIR/advisor-archive.json" "$advisor_token")
expect_status 403 "$status" 'advisor cannot soft-delete vehicle'

status=$(request DELETE "/api/vehicles/$vehicle_id" "$TMP_DIR/admin-archive.json" "$admin_token")
expect_status 204 "$status" 'admin soft-deletes vehicle'

status=$(request GET "/api/vehicles/$vehicle_id" "$TMP_DIR/deleted-vehicle.json" "$admin_token")
expect_status 404 "$status" 'soft-deleted vehicle is hidden'

echo '=== direct downstream exposure ==='
if curl -fsS --connect-timeout 2 --max-time 3 "http://127.0.0.1:8081/api/vehicles" >/dev/null 2>&1; then
  fail 'vehicle-service port 8081 is directly reachable from the host'
fi
echo 'PASS: downstream port 8081 is not published'

echo 'AUTH TEST PASSED'
