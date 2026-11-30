#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT_DIR"

if [[ -f .env ]]; then
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="${line%$'\r'}"
    [[ -z "$line" || "$line" == \#* ]] && continue
    key="${line%%=*}"
    value="${line#*=}"
    export "$key=$value"
  done < .env
fi

: "${DEMO_ADMIN_PASSWORD:?DEMO_ADMIN_PASSWORD is required in .env}"
: "${NACOS_PASSWORD:?NACOS_PASSWORD is required in .env}"

BASE_URL="${BASE_URL:-http://localhost:${GATEWAY_PORT:-8080}}"
NACOS_CONSOLE_URL="${NACOS_CONSOLE_URL:-http://localhost:${NACOS_CONSOLE_PORT:-18080}}"
CONFIG_ENV="${CONFIG_ENV:-dev}"
NAMESPACE_ID="${NACOS_NAMESPACE:-public}"
GROUP_NAME="${NACOS_CONFIG_GROUP:-PERSONAL_GROUP}"
DATA_ID="part-service-${CONFIG_ENV}.yaml"
CONFIG_FILE="$ROOT_DIR/nacos-config/$CONFIG_ENV/$DATA_ID"

command -v curl >/dev/null || { echo "curl is required" >&2; exit 1; }
command -v python3 >/dev/null || { echo "python3 is required" >&2; exit 1; }

json_get() {
  python3 -c 'import json,sys; value=json.load(sys.stdin)[sys.argv[1]]; print(value)' "$1"
}
command -v docker >/dev/null || { echo "docker is required" >&2; exit 1; }
[[ -f "$CONFIG_FILE" ]] || { echo "config file not found: $CONFIG_FILE" >&2; exit 1; }

NACOS_LOGIN="$(curl -fsS -X POST "$NACOS_CONSOLE_URL/v3/auth/user/login" \
  --data-urlencode "username=nacos" \
  --data-urlencode "password=$NACOS_PASSWORD")"
NACOS_TOKEN="$(printf '%s' "$NACOS_LOGIN" | json_get accessToken)"

LOGIN_BODY="$(python3 -c 'import json,sys; print(json.dumps({"username":sys.argv[1],"password":sys.argv[2]}))' admin "$DEMO_ADMIN_PASSWORD")"
APP_LOGIN="$(curl -fsS -X POST "$BASE_URL/api/auth/login" \
  -H 'Content-Type: application/json' -d "$LOGIN_BODY")"
APP_TOKEN="$(printf '%s' "$APP_LOGIN" | json_get token)"

publish_file() {
  local file="$1"
  curl -fsS -X POST "$NACOS_CONSOLE_URL/v3/console/cs/config" \
    -H "Authorization: Bearer $NACOS_TOKEN" \
    -H "accessToken: $NACOS_TOKEN" \
    --data-urlencode "dataId=$DATA_ID" \
    --data-urlencode "groupName=$GROUP_NAME" \
    --data-urlencode "namespaceId=$NAMESPACE_ID" \
    --data-urlencode "type=yaml" \
    --data-urlencode "content@$file" >/dev/null
}

publish_content() {
  local content="$1"
  curl -fsS -X POST "$NACOS_CONSOLE_URL/v3/console/cs/config" \
    -H "Authorization: Bearer $NACOS_TOKEN" \
    -H "accessToken: $NACOS_TOKEN" \
    --data-urlencode "dataId=$DATA_ID" \
    --data-urlencode "groupName=$GROUP_NAME" \
    --data-urlencode "namespaceId=$NAMESPACE_ID" \
    --data-urlencode "type=yaml" \
    --data-urlencode "content=$content" >/dev/null
}

restore_config() {
  publish_file "$CONFIG_FILE" || true
}
trap restore_config EXIT

EXPECTED_THRESHOLD="$(awk '/low-stock-threshold:/ {print $2; exit}' "$CONFIG_FILE" | tr -d '\r')"
publish_file "$CONFIG_FILE"
BEFORE_JSON=""
BEFORE_ENV=""
BEFORE_THRESHOLD=""
for _ in $(seq 1 30); do
  sleep 1
  BEFORE_JSON="$(curl -fsS "$BASE_URL/api/parts/config" \
    -H "Authorization: Bearer $APP_TOKEN")"
  BEFORE_ENV="$(printf '%s' "$BEFORE_JSON" | json_get environment)"
  BEFORE_THRESHOLD="$(printf '%s' "$BEFORE_JSON" | json_get lowStockThreshold)"
  if [[ "$BEFORE_THRESHOLD" == "$EXPECTED_THRESHOLD" ]]; then
    break
  fi
done

[[ "$BEFORE_ENV" == "$CONFIG_ENV" ]] || {
  echo "environment mismatch: expected=$CONFIG_ENV actual=$BEFORE_ENV" >&2
  exit 1
}
[[ "$BEFORE_THRESHOLD" == "$EXPECTED_THRESHOLD" ]] || {
  echo "threshold mismatch: expected=$EXPECTED_THRESHOLD actual=$BEFORE_THRESHOLD" >&2
  exit 1
}

CONTAINER_ID="$(timeout 8s docker compose ps -q part-service 2>/dev/null | tr -d '\r' || true)"
STARTED_BEFORE=""
if [[ -n "$CONTAINER_ID" ]]; then
  STARTED_BEFORE="$(timeout 8s docker inspect "$CONTAINER_ID" --format '{{.State.StartedAt}}' 2>/dev/null | tr -d '\r' || true)"
fi

if [[ "$BEFORE_THRESHOLD" == "7" ]]; then
  TARGET_THRESHOLD=5
else
  TARGET_THRESHOLD=7
fi
TARGET_CONTENT="$(printf 'maintenance:\n  environment: %s\n  part:\n    low-stock-threshold: %s\n' \
  "$CONFIG_ENV" "$TARGET_THRESHOLD")"
publish_content "$TARGET_CONTENT"

AFTER_THRESHOLD="$BEFORE_THRESHOLD"
for _ in $(seq 1 30); do
  sleep 1
  AFTER_JSON="$(curl -fsS "$BASE_URL/api/parts/config" \
    -H "Authorization: Bearer $APP_TOKEN")"
  AFTER_THRESHOLD="$(printf '%s' "$AFTER_JSON" | json_get lowStockThreshold)"
  if [[ "$AFTER_THRESHOLD" == "$TARGET_THRESHOLD" ]]; then
    break
  fi
done

[[ "$AFTER_THRESHOLD" == "$TARGET_THRESHOLD" ]] || {
  echo "dynamic refresh failed: expected=$TARGET_THRESHOLD actual=$AFTER_THRESHOLD" >&2
  exit 1
}

CONTAINER_AFTER=""
STARTED_AFTER=""
if [[ -n "$CONTAINER_ID" ]]; then
  CONTAINER_AFTER="$(timeout 8s docker compose ps -q part-service 2>/dev/null | tr -d '\r' || true)"
  if [[ -n "$CONTAINER_AFTER" ]]; then
    STARTED_AFTER="$(timeout 8s docker inspect "$CONTAINER_AFTER" --format '{{.State.StartedAt}}' 2>/dev/null | tr -d '\r' || true)"
  fi
  [[ "$CONTAINER_ID" == "$CONTAINER_AFTER" ]] || {
    echo "part-service container changed during refresh" >&2
    exit 1
  }
  [[ "$STARTED_BEFORE" == "$STARTED_AFTER" ]] || {
    echo "part-service restarted during refresh" >&2
    exit 1
  }
fi

python3 -c 'import json,sys
print(json.dumps({
  "status": "PASS",
  "environment": sys.argv[1],
  "dataId": sys.argv[2],
  "group": sys.argv[3],
  "beforeThreshold": int(sys.argv[4]),
  "afterThreshold": int(sys.argv[5]),
  "containerCheckPerformed": bool(sys.argv[6]),
  "sameContainer": bool(sys.argv[7]),
  "sameStartedAt": bool(sys.argv[8]),
  "container": sys.argv[6],
  "startedAt": sys.argv[9]
}, ensure_ascii=False, indent=2))' "$BEFORE_ENV" "$DATA_ID" "$GROUP_NAME" "$BEFORE_THRESHOLD" "$AFTER_THRESHOLD" "$CONTAINER_ID" "$([[ -n "$CONTAINER_ID" && "$CONTAINER_ID" == "$CONTAINER_AFTER" ]] && echo true || echo false)" "$([[ -n "$STARTED_BEFORE" && "$STARTED_BEFORE" == "$STARTED_AFTER" ]] && echo true || echo false)" "$STARTED_BEFORE"
