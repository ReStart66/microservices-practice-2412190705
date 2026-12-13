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
  local args=(-sS --max-time 20 -o "$output" -w '%{http_code}' -X "$method" "$BASE_URL$path")
  [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n "$body" ]] && args+=(-H 'Content-Type: application/json' -d "$body")
  curl "${args[@]}"
}

extract_id() {
  sed -n 's/.*"id":"\([^"]*\)".*/\1/p' "$1" | head -n 1
}

echo '=== login ==='
login_body=$(printf '{"username":"admin","password":"%s"}' "$DEMO_ADMIN_PASSWORD")
status=$(request POST /api/auth/login "$TMP_DIR/login.json" "" "$login_body")
[ "$status" = "200" ] || fail "login expected 200, got $status"
token=$(sed -n 's/.*"token":"\([^"]*\)".*/\1/p' "$TMP_DIR/login.json" | head -n 1)
[ -n "$token" ] || fail 'login token not found'
echo 'PASS: admin login -> 200'

suffix=$(date +%s)

echo '=== create vehicle ==='
vehicle_body=$(printf '{"ownerName":"Messaging Test","plateNumber":"MSG-%s","brand":"Volkswagen","model":"Magotan","mileage":52000}' "$suffix")
status=$(request POST /api/vehicles "$TMP_DIR/vehicle.json" "$token" "$vehicle_body")
[ "$status" = "201" ] || { cat "$TMP_DIR/vehicle.json"; fail "create vehicle expected 201, got $status"; }
vehicle_id=$(extract_id "$TMP_DIR/vehicle.json")
[ -n "$vehicle_id" ] || fail 'vehicle id not found'
echo "PASS: vehicle created -> $vehicle_id"

echo '=== create part ==='
part_body=$(printf '{"code":"MSG-PART-%s","name":"Oil Filter","stockQuantity":20}' "$suffix")
status=$(request POST /api/parts "$TMP_DIR/part.json" "$token" "$part_body")
[ "$status" = "201" ] || { cat "$TMP_DIR/part.json"; fail "create part expected 201, got $status"; }
part_id=$(extract_id "$TMP_DIR/part.json")
[ -n "$part_id" ] || fail 'part id not found'
echo "PASS: part created -> $part_id"

echo '=== create work order and publish event ==='
order_body=$(printf '{"vehicleId":"%s","partId":"%s","partQuantity":2,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"RabbitMQ async notification test"}' "$vehicle_id" "$part_id")
status=$(request POST /api/work-orders "$TMP_DIR/order.json" "$token" "$order_body")
[ "$status" = "201" ] || { cat "$TMP_DIR/order.json"; fail "create work order expected 201, got $status"; }
work_order_id=$(extract_id "$TMP_DIR/order.json")
[ -n "$work_order_id" ] || fail 'work order id not found'
echo "PASS: work order created -> $work_order_id"

echo '=== wait for asynchronous notification ==='
notification_found=0
for _ in $(seq 1 30); do
  status=$(request GET "/api/notifications/work-order/$work_order_id" "$TMP_DIR/notification.json" "$token")
  if [ "$status" = "200" ] && grep -q "\"workOrderId\":\"$work_order_id\"" "$TMP_DIR/notification.json"; then
    notification_found=1
    break
  fi
  sleep 1
done

if [ "$notification_found" != "1" ]; then
  echo 'Queue state:' >&2
  docker compose exec -T rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged consumers >&2 || true
  echo 'Recent service logs:' >&2
  docker compose logs --since=5m work-order-service notification-service >&2 || true
  fail 'notification was not consumed within 30 seconds'
fi

echo 'PASS: asynchronous notification received'
cat "$TMP_DIR/notification.json"
echo

echo '=== queue and logs ==='
docker compose exec -T rabbitmq rabbitmqctl list_queues name messages_ready messages_unacknowledged consumers
docker compose logs --since=5m work-order-service notification-service \
  | grep -E 'WORK_ORDER_EVENT_SENT|WORK_ORDER_EVENT_CONSUMED' \
  | tail -n 4

echo '=== cleanup ==='
status=$(request POST "/api/work-orders/$work_order_id/cancel" "$TMP_DIR/cancel.json" "$token")
[ "$status" = "200" ] || fail "cancel work order expected 200, got $status"
echo 'PASS: work order cancelled and part reservation released'
echo 'MESSAGE TEST PASSED'
