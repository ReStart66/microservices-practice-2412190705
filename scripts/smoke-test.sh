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
NACOS_CONSOLE_URL="${NACOS_CONSOLE_URL:-http://localhost:18080}"
: "${DEMO_ADMIN_PASSWORD:?DEMO_ADMIN_PASSWORD is required}"
TMP_DIR="${TMPDIR:-/tmp}/maintenance-smoke-$$"
mkdir -p "$TMP_DIR"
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

echo '=== Nacos and gateway health ==='
curl -fsS --max-time 10 "$NACOS_CONSOLE_URL/" >/dev/null \
  || fail "Nacos console is not reachable at $NACOS_CONSOLE_URL"
echo "Nacos console reachable: $NACOS_CONSOLE_URL"
status=$(request GET /api/health "$TMP_DIR/health.json")
[ "$status" = "200" ] || fail "gateway health expected 200, got $status"
grep -q '"status":"UP"' "$TMP_DIR/health.json" || fail 'gateway health is not UP'

login_body=$(printf '{"username":"admin","password":"%s"}' "$DEMO_ADMIN_PASSWORD")
status=$(request POST /api/auth/login "$TMP_DIR/login.json" "" "$login_body")
[ "$status" = "200" ] || fail "login expected 200, got $status"
token=$(sed -n 's/.*"token":"\([^"]*\)".*/\1/p' "$TMP_DIR/login.json" | head -n 1)
[ -n "$token" ] || fail 'login token not found'

suffix=$(date +%s)
vehicle_body=$(printf '{"ownerName":"Smoke Tester","plateNumber":"W09-%s","brand":"Volkswagen","model":"Magotan","mileage":60000}' "$suffix")
status=$(request POST /api/vehicles "$TMP_DIR/vehicle.json" "$token" "$vehicle_body")
[ "$status" = "201" ] || { cat "$TMP_DIR/vehicle.json"; fail "create vehicle expected 201, got $status"; }
vehicle_id=$(extract_id "$TMP_DIR/vehicle.json")
[ -n "$vehicle_id" ] || fail "vehicle id not found"

part_body=$(printf '{"code":"W09-PART-%s","name":"Oil Filter","stockQuantity":5}' "$suffix")
status=$(request POST /api/parts "$TMP_DIR/part.json" "$token" "$part_body")
[ "$status" = "201" ] || { cat "$TMP_DIR/part.json"; fail "create part expected 201, got $status"; }
part_id=$(extract_id "$TMP_DIR/part.json")
[ -n "$part_id" ] || fail "part id not found"

order_body=$(printf '{"vehicleId":"%s","partId":"%s","partQuantity":2,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"Authenticated smoke test"}' "$vehicle_id" "$part_id")
status=$(request POST /api/work-orders "$TMP_DIR/order.json" "$token" "$order_body")
[ "$status" = "201" ] || { cat "$TMP_DIR/order.json"; fail "create work order expected 201, got $status"; }
order_id=$(extract_id "$TMP_DIR/order.json")
[ -n "$order_id" ] || fail "work order id not found"

status=$(request GET "/api/work-orders/$order_id" "$TMP_DIR/order-read.json" "$token")
[ "$status" = "200" ] || fail "work order query expected 200, got $status"
grep -q '"status":"CREATED"' "$TMP_DIR/order-read.json" || fail 'work order status is not CREATED'

status=$(request GET "/api/parts/$part_id" "$TMP_DIR/part-read.json" "$token")
[ "$status" = "200" ] || fail "part query expected 200, got $status"
grep -q '"reservedQuantity":2' "$TMP_DIR/part-read.json" || fail 'reserved quantity is not 2'

management_url="${RABBITMQ_MANAGEMENT_URL:-http://localhost:15672}"
curl -fsS --max-time 10 "$management_url/" >/dev/null \
  || fail "RabbitMQ management is not reachable at $management_url"

notification_found=0
for _ in $(seq 1 30); do
  status=$(request GET "/api/notifications/work-order/$order_id" "$TMP_DIR/notification.json" "$token")
  if [ "$status" = "200" ] && grep -q "\"workOrderId\":\"$order_id\"" "$TMP_DIR/notification.json"; then
    notification_found=1
    break
  fi
  sleep 1
done
[ "$notification_found" = "1" ] || fail 'asynchronous notification was not created'

echo 'SMOKE TEST PASSED'
