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
WAIT_SECONDS="${SCALING_WAIT_SECONDS:-60}"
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
  local headers="$4"
  local token="${5:-}"
  local body="${6:-}"
  local args=(-sS --max-time 20 -D "$headers" -o "$output" -w '%{http_code}'
    -X "$method" "$BASE_URL$path")
  [[ -n "$token" ]] && args+=(-H "Authorization: Bearer $token")
  [[ -n "$body" ]] && args+=(-H 'Content-Type: application/json' -d "$body")
  curl "${args[@]}"
}

extract_id() {
  sed -n 's/.*"id":"\([^"]*\)".*/\1/p' "$1" | head -n 1
}

instance_header() {
  awk 'BEGIN { IGNORECASE=1 }
    /^X-Service-Instance:/ {
      sub(/\r$/, "", $2)
      print $2
    }' "$1" | tail -n 1
}

instance_ids() {
  docker compose ps -q vehicle-service | sed '/^$/d'
}

instance_count() {
  instance_ids | wc -l | tr -d ' '
}

compose_up_vehicle() {
  local expected="$1"
  local deadline=$((SECONDS + WAIT_SECONDS))
  while (( SECONDS < deadline )); do
    if docker compose up -d --scale vehicle-service="$expected" --no-recreate vehicle-service >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
  done
  fail "docker compose could not scale vehicle-service to $expected instances"
}

stop_container() {
  local container_id="$1"
  local deadline=$((SECONDS + WAIT_SECONDS))
  while (( SECONDS < deadline )); do
    if docker stop "$container_id" >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
  done
  fail "could not stop original vehicle-service instance: $container_id"
}

wait_instance_count() {
  local expected="$1"
  local deadline=$((SECONDS + WAIT_SECONDS))
  while (( SECONDS < deadline )); do
    if [[ "$(instance_count)" == "$expected" ]]; then
      return 0
    fi
    sleep 2
  done
  docker compose ps vehicle-service >&2 || true
  fail "vehicle-service expected $expected running instances"
}

wait_for_vehicle_http() {
  local path="$1"
  local expected="$2"
  local output="$3"
  local headers="$4"
  local token="$5"
  local deadline=$((SECONDS + WAIT_SECONDS))
  local status=""
  while (( SECONDS < deadline )); do
    status=$(request GET "$path" "$output" "$headers" "$token" || true)
    if [[ "$status" == "$expected" ]]; then
      return 0
    fi
    sleep 2
  done
  cat "$output" 2>/dev/null || true
  fail "GET $path expected HTTP $expected, last status=$status"
}

login() {
  local deadline=$((SECONDS + WAIT_SECONDS))
  local body='{"username":"admin","password":"'"$DEMO_ADMIN_PASSWORD"'"}'
  local status=""
  while (( SECONDS < deadline )); do
    status=$(request POST /api/auth/login "$TMP_DIR/login.json" "$TMP_DIR/login.headers" "" "$body" || true)
    if [[ "$status" == "200" ]]; then
      sed -n 's/.*"token":"\([^"]*\)".*/\1/p' "$TMP_DIR/login.json" | head -n 1
      return 0
    fi
    sleep 2
  done
  fail "admin login did not become available, last status=$status"
}

create_vehicle() {
  local suffix="$1"
  local output="$2"
  local headers="$3"
  local token="$4"
  local body
  body=$(printf '{"ownerName":"Scaling Test","plateNumber":"%s","brand":"Volkswagen","model":"Magotan","mileage":52000}' "$suffix")
  local deadline=$((SECONDS + WAIT_SECONDS))
  local status=""
  while (( SECONDS < deadline )); do
    status=$(request POST /api/vehicles "$output" "$headers" "$token" "$body" || true)
    if [[ "$status" == "201" ]]; then
      return 0
    fi
    case "$status" in
      500|502|503|504)
        sleep 2
        ;;
      *)
        cat "$output" 2>/dev/null || true
        fail "create vehicle expected 201, got $status"
        ;;
    esac
  done
  cat "$output" 2>/dev/null || true
  fail "create vehicle did not succeed before timeout, last status=$status"
}

assert_vehicle() {
  local id="$1"
  local plate="$2"
  local output="$3"
  local headers="$4"
  local token="$5"
  wait_for_vehicle_http "/api/vehicles/$id" 200 "$output" "$headers" "$token"
  grep -q "\"id\":\"$id\"" "$output" || fail "vehicle id changed or missing: $id"
  grep -q "\"plateNumber\":\"$plate\"" "$output" || fail "plate number changed or missing: $plate"
}

echo '=== prepare single instance ==='
compose_up_vehicle 1
wait_instance_count 1
ORIGINAL_ID="$(instance_ids | head -n 1)"
[[ -n "$ORIGINAL_ID" ]] || fail 'original vehicle-service container id not found'
echo "PASS: one vehicle-service instance -> $ORIGINAL_ID"

TOKEN="$(login)"
[[ -n "$TOKEN" ]] || fail 'admin token not found'
wait_for_vehicle_http /api/vehicles 200 "$TMP_DIR/vehicles.json" "$TMP_DIR/vehicles.headers" "$TOKEN"
echo 'PASS: gateway and vehicle-service are ready'

suffix=$(date +%Y%m%d%H%M%S)
PLATE_ONE="SCALE-A-$suffix"
create_vehicle "$PLATE_ONE" "$TMP_DIR/vehicle-1.json" "$TMP_DIR/vehicle-1.headers" "$TOKEN"
VEHICLE_ONE="$(extract_id "$TMP_DIR/vehicle-1.json")"
[[ -n "$VEHICLE_ONE" ]] || fail 'first vehicle id not found'
assert_vehicle "$VEHICLE_ONE" "$PLATE_ONE" "$TMP_DIR/vehicle-1-read.json" "$TMP_DIR/vehicle-1-read.headers" "$TOKEN"
echo "PASS: baseline vehicle created and read -> id=$VEHICLE_ONE plate=$PLATE_ONE"

echo '=== scale to two instances ==='
compose_up_vehicle 2
wait_instance_count 2
docker compose ps vehicle-service || true
wait_for_vehicle_http "/api/vehicles/$VEHICLE_ONE" 200 "$TMP_DIR/two-read.json" "$TMP_DIR/two-read.headers" "$TOKEN"
echo 'PASS: baseline record remains readable with two instances'

INSTANCES=""
ROUTING_DEADLINE=$((SECONDS + WAIT_SECONDS))
while (( SECONDS < ROUTING_DEADLINE )); do
  status=$(request GET "/api/vehicles/$VEHICLE_ONE" "$TMP_DIR/instance-read.json" "$TMP_DIR/instance-read.headers" "$TOKEN")
  if [[ "$status" == "200" ]]; then
    instance="$(instance_header "$TMP_DIR/instance-read.headers")"
    [[ -n "$instance" ]] || fail 'X-Service-Instance header not found'
    INSTANCES="$(printf '%s\n%s\n' "$INSTANCES" "$instance" | awk 'NF')"
    if [[ "$(printf '%s\n' "$INSTANCES" | sort -u | wc -l | tr -d ' ')" -ge 2 ]]; then
      break
    fi
  fi
  sleep 2
done
UNIQUE_INSTANCES="$(printf '%s\n' "$INSTANCES" | sort -u | awk 'NF')"
UNIQUE_COUNT="$(printf '%s\n' "$UNIQUE_INSTANCES" | awk 'NF' | wc -l | tr -d ' ')"
[[ "$UNIQUE_COUNT" -ge 2 ]] || fail "gateway did not reach both instances: $INSTANCES"
echo 'PASS: gateway requests reached both instances:'
printf '%s\n' "$UNIQUE_INSTANCES"

echo '=== stop the original instance ==='
stop_container "$ORIGINAL_ID"
wait_instance_count 1
REMAINING_ID="$(instance_ids | head -n 1)"
[[ "$REMAINING_ID" != "$ORIGINAL_ID" ]] || fail 'original instance still appears to be running'
assert_vehicle "$VEHICLE_ONE" "$PLATE_ONE" "$TMP_DIR/after-stop-read.json" "$TMP_DIR/after-stop-read.headers" "$TOKEN"
STOP_INSTANCE="$(instance_header "$TMP_DIR/after-stop-read.headers")"
echo "PASS: original stopped; remaining instance=$STOP_INSTANCE still reads baseline id=$VEHICLE_ONE"

PLATE_TWO="SCALE-B-$suffix"
create_vehicle "$PLATE_TWO" "$TMP_DIR/vehicle-2.json" "$TMP_DIR/vehicle-2.headers" "$TOKEN"
VEHICLE_TWO="$(extract_id "$TMP_DIR/vehicle-2.json")"
[[ -n "$VEHICLE_TWO" ]] || fail 'second vehicle id not found'
assert_vehicle "$VEHICLE_TWO" "$PLATE_TWO" "$TMP_DIR/vehicle-2-read.json" "$TMP_DIR/vehicle-2-read.headers" "$TOKEN"
echo "PASS: remaining instance can write and read a new vehicle -> id=$VEHICLE_TWO"

echo '=== restore, then scale back to one instance ==='
compose_up_vehicle 2
wait_instance_count 2
echo 'PASS: original instance restored and two instances are running'

compose_up_vehicle 1
wait_instance_count 1
echo 'PASS: scaled back to one instance'

assert_vehicle "$VEHICLE_ONE" "$PLATE_ONE" "$TMP_DIR/final-1.json" "$TMP_DIR/final-1.headers" "$TOKEN"
assert_vehicle "$VEHICLE_TWO" "$PLATE_TWO" "$TMP_DIR/final-2.json" "$TMP_DIR/final-2.headers" "$TOKEN"
echo 'PASS: both records remain readable after scale-down:'
printf '  %s | %s\n' "$VEHICLE_ONE" "$PLATE_ONE"
printf '  %s | %s\n' "$VEHICLE_TWO" "$PLATE_TWO"

echo 'SCALING TEST PASSED'
