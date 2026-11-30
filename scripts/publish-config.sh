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

: "${NACOS_PASSWORD:?NACOS_PASSWORD is required in .env}"
NACOS_CONSOLE_URL="${NACOS_CONSOLE_URL:-http://localhost:${NACOS_CONSOLE_PORT:-18080}}"
NAMESPACE_ID="${NACOS_NAMESPACE:-public}"
GROUP_NAME="${NACOS_CONFIG_GROUP:-PERSONAL_GROUP}"

command -v curl >/dev/null || { echo "curl is required" >&2; exit 1; }
command -v python3 >/dev/null || { echo "python3 is required" >&2; exit 1; }

LOGIN_RESPONSE="$(curl -fsS -X POST "$NACOS_CONSOLE_URL/v3/auth/user/login" \
  --data-urlencode "username=nacos" \
  --data-urlencode "password=$NACOS_PASSWORD")"
NACOS_TOKEN="$(printf '%s' "$LOGIN_RESPONSE" | python3 -c 'import json,sys; print(json.load(sys.stdin)["accessToken"])')"

publish_file() {
  local file="$1"
  local data_id
  data_id="$(basename "$file")"
  curl -fsS -X POST "$NACOS_CONSOLE_URL/v3/console/cs/config" \
    -H "Authorization: Bearer $NACOS_TOKEN" \
    -H "accessToken: $NACOS_TOKEN" \
    --data-urlencode "dataId=$data_id" \
    --data-urlencode "groupName=$GROUP_NAME" \
    --data-urlencode "namespaceId=$NAMESPACE_ID" \
    --data-urlencode "type=yaml" \
    --data-urlencode "content@$file" >/dev/null
  echo "published $data_id"
}

publish_file "$ROOT_DIR/nacos-config/common-mysql.yaml"
publish_file "$ROOT_DIR/nacos-config/common-feign.yaml"
publish_file "$ROOT_DIR/nacos-config/dev/part-service-dev.yaml"
publish_file "$ROOT_DIR/nacos-config/dev/work-order-service-dev.yaml"
publish_file "$ROOT_DIR/nacos-config/dev/gateway-service-dev.yaml"
publish_file "$ROOT_DIR/nacos-config/test/part-service-test.yaml"
publish_file "$ROOT_DIR/nacos-config/test/work-order-service-test.yaml"
publish_file "$ROOT_DIR/nacos-config/test/gateway-service-test.yaml"

echo "Nacos configs published to namespace=$NAMESPACE_ID group=$GROUP_NAME"
