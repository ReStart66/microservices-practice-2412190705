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
: "${DEMO_ADMIN_PASSWORD:?DEMO_ADMIN_PASSWORD is required}"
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
  [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n "$body" ]] && args+=(-H 'Content-Type: application/json' -d "$body")
  curl "${args[@]}"
}

extract_id() {
  sed -n 's/.*"id":"\([^"]*\)".*/\1/p' "$1" | head -n 1
}

create_vehicle() {
  local suffix="$1"
  local output="$2"
  local token="$3"
  local body
  body=$(printf '{"ownerName":"E2E Owner","plateNumber":"E2E-%s","brand":"Volkswagen","model":"Magotan","mileage":50000}' "$suffix")
  local status
  status=$(request POST /api/vehicles "$output" "$token" "$body")
  [ "$status" = "201" ] || { cat "$output"; fail "create vehicle expected 201, got $status"; }
  local id
  id=$(extract_id "$output")
  [ -n "$id" ] || fail "vehicle id not found"
  printf '%s' "$id"
}

echo '=== authenticated gateway ==='
status=$(request GET /api/health "$TMP_DIR/health.json")
[ "$status" = "200" ] || fail "gateway health expected 200, got $status"
login_body=$(printf '{"username":"admin","password":"%s"}' "$DEMO_ADMIN_PASSWORD")
status=$(request POST /api/auth/login "$TMP_DIR/login.json" "" "$login_body")
[ "$status" = "200" ] || fail "login expected 200, got $status"
token=$(sed -n 's/.*"token":"\([^"]*\)".*/\1/p' "$TMP_DIR/login.json" | head -n 1)
[ -n "$token" ] || fail 'login token not found'

suffix=$(date +%s)
vehicle_id=$(create_vehicle "$suffix" "$TMP_DIR/vehicle.json" "$token")
vehicle_id_2=$(create_vehicle "${suffix}-recovery" "$TMP_DIR/vehicle2.json" "$token")
part_body=$(printf '{"code":"E2E-PART-%s","name":"Brake Pad","stockQuantity":20}' "$suffix")
status=$(request POST /api/parts "$TMP_DIR/part.json" "$token" "$part_body")
[ "$status" = "201" ] || { cat "$TMP_DIR/part.json"; fail "create part expected 201, got $status"; }
part_id=$(extract_id "$TMP_DIR/part.json")

order_body=$(printf '{"vehicleId":"%s","partId":"%s","partQuantity":2,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"OpenFeign e2e flow"}' "$vehicle_id" "$part_id")
status=$(request POST /api/work-orders "$TMP_DIR/order.json" "$token" "$order_body")
[ "$status" = "201" ] || { cat "$TMP_DIR/order.json"; fail "create work order expected 201, got $status"; }
order_id=$(extract_id "$TMP_DIR/order.json")
[ -n "$order_id" ] || fail "work order id not found"

status=$(request POST /api/work-orders "$TMP_DIR/duplicate.json" "$token" "$order_body")
[ "$status" = "409" ] || fail "duplicate active work order expected 409, got $status"
status=$(request GET "/api/parts/$part_id" "$TMP_DIR/part-read.json" "$token")
[ "$status" = "200" ] || fail "part query expected 200, got $status"
grep -q '"reservedQuantity":2' "$TMP_DIR/part-read.json" || fail 'reserved quantity is not 2'

status=$(request DELETE "/api/parts/$part_id" "$TMP_DIR/part-delete-blocked.json" "$token")
[ "$status" = "409" ] || fail "part with reservation expected 409 on delete, got $status"

echo '=== idempotent work-order cancellation ==='
status=$(request POST "/api/work-orders/$order_id/cancel" "$TMP_DIR/cancel.json" "$token")
[ "$status" = "200" ] || { cat "$TMP_DIR/cancel.json"; fail "cancel work order expected 200, got $status"; }
grep -q '"status":"CANCELLED"' "$TMP_DIR/cancel.json" || fail 'work order status is not CANCELLED'

status=$(request POST "/api/work-orders/$order_id/cancel" "$TMP_DIR/cancel-again.json" "$token")
[ "$status" = "200" ] || fail "repeated cancel expected 200, got $status"

status=$(request GET "/api/parts/$part_id" "$TMP_DIR/part-released.json" "$token")
[ "$status" = "200" ] || fail "part query after cancel expected 200, got $status"
grep -q '"reservedQuantity":0' "$TMP_DIR/part-released.json" || fail 'reserved quantity was not released'

recovery_body=$(printf '{"vehicleId":"%s","partId":"%s","partQuantity":1,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"Feign recovery flow"}' "$vehicle_id_2" "$part_id")

echo '=== vehicle-service unavailable ==='
docker compose stop vehicle-service >/dev/null
sleep 8
status=$(request POST /api/work-orders "$TMP_DIR/failure.json" "$token" "$recovery_body")
[ "$status" = "503" ] || { cat "$TMP_DIR/failure.json"; fail "dependency failure expected 503, got $status"; }
status=$(request GET "/api/work-orders?vehicleId=$vehicle_id_2" "$TMP_DIR/failure-list.json" "$token")
[ "$status" = "200" ] || fail "query after failure expected 200, got $status"
grep -q '^\[\]$' "$TMP_DIR/failure-list.json" || { cat "$TMP_DIR/failure-list.json"; fail "failed request wrote a work order"; }

echo '=== vehicle-service recovery ==='
docker compose start vehicle-service >/dev/null
recovered=0
for _ in $(seq 1 30); do
  if body=$(curl -sS --max-time 5 -H "Authorization: Bearer $token" "$BASE_URL/api/vehicles/$vehicle_id_2" 2>/dev/null) \
      && echo "$body" | grep -q '"id"'; then
    status=$(request POST /api/work-orders "$TMP_DIR/recovered.json" "$token" "$recovery_body")
    if [ "$status" = "201" ]; then
      recovered=1
      break
    fi
  fi
  sleep 2
done
[ "$recovered" = "1" ] || { cat "$TMP_DIR/recovered.json" 2>/dev/null || true; fail "recovery work order did not return 201"; }
recovered_id=$(extract_id "$TMP_DIR/recovered.json")
[ -n "$recovered_id" ] || fail "recovered work order id not found"
status=$(request GET "/api/work-orders/$recovered_id" "$TMP_DIR/recovered-read.json" "$token")
[ "$status" = "200" ] || fail "recovered work order query expected 200, got $status"

status=$(request POST "/api/work-orders/$recovered_id/cancel" "$TMP_DIR/recovered-cancel.json" "$token")
[ "$status" = "200" ] || fail "recovered work order cancel expected 200, got $status"

status=$(request DELETE "/api/parts/$part_id" "$TMP_DIR/part-archive.json" "$token")
[ "$status" = "204" ] || fail "part without reservation expected 204 on delete, got $status"
status=$(request GET "/api/parts/$part_id" "$TMP_DIR/part-deleted.json" "$token")
[ "$status" = "404" ] || fail "soft-deleted part expected 404, got $status"

echo 'E2E TEST PASSED'