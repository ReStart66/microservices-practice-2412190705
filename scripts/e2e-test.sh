#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

VEHICLE_URL="${VEHICLE_URL:-http://localhost:8081}"
WORK_ORDER_URL="${WORK_ORDER_URL:-http://localhost:8082}"
PART_URL="${PART_URL:-http://localhost:8083}"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT

fail() {
  echo "FAIL: $*" >&2
  exit 1
}

health() {
  local name="$1"
  local url="$2"
  local body
  body="$(curl -fsS --max-time 10 "$url/actuator/health")" || fail "$name health request failed"
  echo "$name health: $body"
  echo "$body" | grep -q '"status":"UP"' || fail "$name health is not UP"
}

request() {
  local method="$1"
  local url="$2"
  local output="$3"
  local body="${4:-}"
  if [ -n "$body" ]; then
    curl -sS -o "$output" -w '%{http_code}' -X "$method" "$url" \
      -H 'Content-Type: application/json' -d "$body"
  else
    curl -sS -o "$output" -w '%{http_code}' -X "$method" "$url"
  fi
}

extract_id() {
  sed -n 's/.*"id":"\([^"]*\)".*/\1/p' "$1" | head -n 1
}

create_vehicle() {
  local suffix="$1"
  local output="$2"
  local body
  body="$(printf '{"ownerName":"E2E Owner","plateNumber":"E2E-%s","brand":"Volkswagen","model":"Magotan","mileage":50000}' "$suffix")"
  local status
  status="$(request POST "$VEHICLE_URL/api/vehicles" "$output" "$body")"
  [ "$status" = "201" ] || { cat "$output"; fail "create vehicle expected 201, got $status"; }
  local id
  id="$(extract_id "$output")"
  [ -n "$id" ] || fail "vehicle id not found"
  printf '%s' "$id"
}

echo '=== health checks ==='
health vehicle-service "$VEHICLE_URL"
health part-service "$PART_URL"
health work-order-service "$WORK_ORDER_URL"

suffix="$(date +%s)"
vehicle_id="$(create_vehicle "$suffix" "$TMP_DIR/vehicle.json")"
vehicle_id_2="$(create_vehicle "${suffix}-recovery" "$TMP_DIR/vehicle2.json")"
echo "vehicles created: $vehicle_id, $vehicle_id_2"

part_body="$(printf '{"code":"E2E-PART-%s","name":"Brake Pad","stockQuantity":20}' "$suffix")"
status="$(request POST "$PART_URL/api/parts" "$TMP_DIR/part.json" "$part_body")"
[ "$status" = "201" ] || { cat "$TMP_DIR/part.json"; fail "create part expected 201, got $status"; }
part_id="$(extract_id "$TMP_DIR/part.json")"
[ -n "$part_id" ] || fail "part id not found"
echo "part created: $part_id"

order_body="$(printf '{"vehicleId":"%s","partId":"%s","partQuantity":2,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"OpenFeign e2e flow"}' "$vehicle_id" "$part_id")"
status="$(request POST "$WORK_ORDER_URL/api/work-orders" "$TMP_DIR/order.json" "$order_body")"
[ "$status" = "201" ] || { cat "$TMP_DIR/order.json"; fail "create work order expected 201, got $status"; }
order_id="$(extract_id "$TMP_DIR/order.json")"
[ -n "$order_id" ] || fail "work order id not found"
echo "work order created via Feign: $order_id"

status="$(request POST "$WORK_ORDER_URL/api/work-orders" "$TMP_DIR/duplicate.json" "$order_body")"
[ "$status" = "409" ] || fail "duplicate active work order expected 409, got $status"
echo "duplicate active work order: 409"

status="$(request GET "$PART_URL/api/parts/$part_id" "$TMP_DIR/part-read.json")"
[ "$status" = "200" ] || fail "part query expected 200, got $status"
grep -q '"reservedQuantity":2' "$TMP_DIR/part-read.json" || { cat "$TMP_DIR/part-read.json"; fail "reserved quantity is not 2"; }
echo "part reservation verified: quantity=2"

status="$(request GET "$WORK_ORDER_URL/api/work-orders/$order_id" "$TMP_DIR/order-read.json")"
[ "$status" = "200" ] || fail "work order query expected 200, got $status"
grep -q '"status":"CREATED"' "$TMP_DIR/order-read.json" || fail "work order status is not CREATED"
echo "work order query verified: CREATED"

recovery_body="$(printf '{"vehicleId":"%s","partId":"%s","partQuantity":1,"serviceAdvisorName":"Advisor","technicianName":"Technician","faultDescription":"Feign recovery flow"}' "$vehicle_id_2" "$part_id")"

echo '=== vehicle-service unavailable ==='
docker compose stop vehicle-service >/dev/null
sleep 8
status="$(request POST "$WORK_ORDER_URL/api/work-orders" "$TMP_DIR/failure.json" "$recovery_body")"
[ "$status" = "503" ] || { cat "$TMP_DIR/failure.json"; fail "dependency failure expected 503, got $status"; }
echo "dependency failure: 503"
status="$(request GET "$WORK_ORDER_URL/api/work-orders?vehicleId=$vehicle_id_2" "$TMP_DIR/failure-list.json")"
[ "$status" = "200" ] || fail "query after failure expected 200, got $status"
grep -q '^\[\]$' "$TMP_DIR/failure-list.json" || { cat "$TMP_DIR/failure-list.json"; fail "failed request wrote a work order"; }
echo "no work order written after dependency failure"

echo '=== vehicle-service recovery ==='
docker compose start vehicle-service >/dev/null
recovered=0
for _ in $(seq 1 20); do
  if body="$(curl -fsS --max-time 5 "$VEHICLE_URL/actuator/health" 2>/dev/null)" && echo "$body" | grep -q '"status":"UP"'; then
    status="$(request POST "$WORK_ORDER_URL/api/work-orders" "$TMP_DIR/recovered.json" "$recovery_body")"
    if [ "$status" = "201" ]; then
      recovered=1
      break
    fi
  fi
  sleep 2
done
[ "$recovered" = "1" ] || { cat "$TMP_DIR/recovered.json" 2>/dev/null || true; fail "recovery work order did not return 201"; }
recovered_id="$(extract_id "$TMP_DIR/recovered.json")"
echo "recovery work order created: $recovered_id"

status="$(request GET "$WORK_ORDER_URL/api/work-orders/$recovered_id" "$TMP_DIR/recovered-read.json")"
[ "$status" = "200" ] || fail "recovered work order query expected 200, got $status"
grep -q '"status":"CREATED"' "$TMP_DIR/recovered-read.json" || fail "recovered work order is not CREATED"

echo 'E2E TEST PASSED'