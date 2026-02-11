#!/usr/bin/env bash
set -euo pipefail

# E2E smoke for: backend + MySQL + auth(refresh) + RBAC + CRUD 落库
#
# 设计目标：
# - 可重复执行：每次创建临时 DB，执行 schema + demo data，然后启动后端并做 curl 验证
# - 默认不依赖 jq（用 python3 解析 JSON）
# - 失败时输出后端日志尾部，便于快速排障

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

MYSQL_HOST="${MYSQL_HOST:-localhost}"
MYSQL_PORT="${MYSQL_PORT:-3306}"
MYSQL_USER="${MYSQL_USER:-root}"
MYSQL_PASSWORD="${MYSQL_PASSWORD:-123456}"

E2E_PORT="${EHR_E2E_PORT:-15320}"
BASE_URL="http://localhost:${E2E_PORT}/api"

JAR_PATH="${ROOT_DIR}/backend/target/ehr-backend-0.0.1-SNAPSHOT.jar"
SCHEMA_SQL="${ROOT_DIR}/backend/src/main/resources/schema.sql"
DATA_SQL="${ROOT_DIR}/backend/src/main/resources/data-mysql.sql"

TS="$(date +%Y%m%d_%H%M%S)"
DB_NAME="ehr_e2e_${TS}_$$"

TMP_DIR="$(mktemp -d)"
COOKIE_JAR="${TMP_DIR}/cookies.txt"
BACKEND_LOG="${TMP_DIR}/backend.log"
BACKEND_PID=""

log() {
  echo "[e2e] $*"
}

mysql_exec() {
  mysql \
    -h "${MYSQL_HOST}" \
    -P "${MYSQL_PORT}" \
    -u "${MYSQL_USER}" \
    -p"${MYSQL_PASSWORD}" \
    "$@"
}

cleanup() {
  set +e
  if [[ -n "${BACKEND_PID}" ]]; then
    kill "${BACKEND_PID}" >/dev/null 2>&1 || true
    wait "${BACKEND_PID}" >/dev/null 2>&1 || true
  fi
  mysql_exec -e "DROP DATABASE IF EXISTS ${DB_NAME};" >/dev/null 2>&1 || true
  rm -rf "${TMP_DIR}" >/dev/null 2>&1 || true
}
trap cleanup EXIT

if [[ -z "${EHR_E2E_SKIP_BUILD:-}" ]]; then
  log "Build backend jar (skipTests)..."
  (cd "${ROOT_DIR}/backend" && mvn -q -DskipTests package)
fi

[[ -f "${JAR_PATH}" ]] || { echo "Jar not found: ${JAR_PATH}" >&2; exit 1; }
[[ -f "${SCHEMA_SQL}" ]] || { echo "schema.sql not found: ${SCHEMA_SQL}" >&2; exit 1; }
[[ -f "${DATA_SQL}" ]] || { echo "data-mysql.sql not found: ${DATA_SQL}" >&2; exit 1; }

log "Create temp database: ${DB_NAME}"
mysql_exec -e "CREATE DATABASE ${DB_NAME} CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;" >/dev/null

log "Apply schema.sql + data-mysql.sql"
mysql_exec "${DB_NAME}" < "${SCHEMA_SQL}"
mysql_exec "${DB_NAME}" < "${DATA_SQL}"

JDBC_URL="jdbc:mysql://${MYSQL_HOST}:${MYSQL_PORT}/${DB_NAME}?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&characterEncoding=utf8"

log "Start backend on :${E2E_PORT}"
java -jar "${JAR_PATH}" \
  --server.port="${E2E_PORT}" \
  --spring.datasource.url="${JDBC_URL}" \
  --spring.datasource.username="${MYSQL_USER}" \
  --spring.datasource.password="${MYSQL_PASSWORD}" \
  >"${BACKEND_LOG}" 2>&1 &
BACKEND_PID="$!"

log "Wait for health..."
ok="0"
for _ in $(seq 1 60); do
  if curl -fsS "${BASE_URL}/actuator/health" >/dev/null 2>&1; then
    ok="1"
    break
  fi
  sleep 1
done
if [[ "${ok}" != "1" ]]; then
  echo "Backend did not become healthy. Log tail:" >&2
  tail -n 200 "${BACKEND_LOG}" >&2 || true
  exit 1
fi

log "Login as admin (admin/admin123)"
LOGIN_RESP="${TMP_DIR}/login.json"
curl -fsS -c "${COOKIE_JAR}" \
  -o "${LOGIN_RESP}" \
  -X POST "${BASE_URL}/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}'
ADMIN_TOKEN="$(python3 - "${LOGIN_RESP}" <<'PY'
import sys, json
obj = json.load(open(sys.argv[1]))
assert obj.get("code") == 0, obj
print(obj["data"]["accessToken"])
PY
)"

log "Refresh token (rotate cookie) -> new access token"
ADMIN_TOKEN_REFRESHED="$(curl -fsS -b "${COOKIE_JAR}" -c "${COOKIE_JAR}" -X POST "${BASE_URL}/auth/refresh")"
[[ -n "${ADMIN_TOKEN_REFRESHED}" ]] || { echo "refresh returned empty token" >&2; exit 1; }
ADMIN_TOKEN="${ADMIN_TOKEN_REFRESHED}"

log "Fetch menu/all and ensure /dashboard exists"
MENU_RESP="${TMP_DIR}/menu_all.json"
curl -fsS "${BASE_URL}/menu/all" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" \
  -o "${MENU_RESP}"
python3 - "${MENU_RESP}" <<'PY'
import sys, json
obj = json.load(open(sys.argv[1]))
assert obj.get("code") == 0, obj
nodes = obj.get("data") or []
paths = set()
stack = list(nodes)
while stack:
    n = stack.pop()
    p = n.get("path") if isinstance(n, dict) else None
    if p:
        paths.add(p)
    children = n.get("children") if isinstance(n, dict) else None
    if children:
        stack.extend(children)
assert "/dashboard" in paths, sorted(list(paths))[:50]
PY

log "Fetch auth/codes and ensure system:* codes exist"
CODES_RESP="${TMP_DIR}/auth_codes.json"
curl -fsS "${BASE_URL}/auth/codes" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" \
  -o "${CODES_RESP}"
python3 - "${CODES_RESP}" <<'PY'
import sys, json
obj = json.load(open(sys.argv[1]))
assert obj.get("code") == 0, obj
codes = obj.get("data") or []
assert any(isinstance(c, str) and c.startswith("system:") for c in codes), codes
PY

log "Fetch role options for user form"
ROLE_OPT_RESP="${TMP_DIR}/role_options.json"
curl -fsS "${BASE_URL}/system/user/role/options" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" \
  -o "${ROLE_OPT_RESP}"
python3 - "${ROLE_OPT_RESP}" <<'PY'
import sys, json
obj = json.load(open(sys.argv[1]))
assert obj.get("code") == 0, obj
items = obj.get("data") or []
assert any((isinstance(i, dict) and i.get("name") == "user") for i in items), items
PY

ROLE_CODE="e2e_role_${TS}"
ROLE_NAME="e2e_role_${TS}"

log "Role CRUD (create -> update -> delete)"
ROLE_CREATE_RESP="${TMP_DIR}/role_create.json"
curl -fsS -X POST "${BASE_URL}/system/role" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d "{\"code\":\"${ROLE_CODE}\",\"name\":\"${ROLE_NAME}\",\"remark\":\"E2E role\",\"status\":1,\"permissions\":[14,15,16]}" \
  -o "${ROLE_CREATE_RESP}"
ROLE_ID="$(python3 - "${ROLE_CREATE_RESP}" <<'PY'
import sys, json
obj = json.load(open(sys.argv[1]))
assert obj.get("code") == 0, obj
print(obj["data"])
PY
)"
ROLE_CNT="$(mysql_exec "${DB_NAME}" -N -B -e "SELECT COUNT(1) FROM sys_role WHERE id=${ROLE_ID} AND code='${ROLE_CODE}';")"
[[ "${ROLE_CNT}" == "1" ]] || { echo "Role not inserted into DB (cnt=${ROLE_CNT})" >&2; exit 1; }

curl -fsS -X PUT "${BASE_URL}/system/role/${ROLE_ID}" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d '{"remark":"E2E role updated"}' >/dev/null

curl -fsS -X DELETE "${BASE_URL}/system/role/${ROLE_ID}" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" >/dev/null

ROLE_CNT="$(mysql_exec "${DB_NAME}" -N -B -e "SELECT COUNT(1) FROM sys_role WHERE id=${ROLE_ID};")"
[[ "${ROLE_CNT}" == "0" ]] || { echo "Role not deleted from DB (cnt=${ROLE_CNT})" >&2; exit 1; }

MENU_PATH="/e2e/${TS}"
log "Menu CRUD (create -> delete)"
MENU_CREATE_RESP="${TMP_DIR}/menu_create.json"
curl -fsS -X POST "${BASE_URL}/system/menu" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d "{\"pid\":14,\"name\":\"E2EEntry\",\"type\":\"menu\",\"path\":\"${MENU_PATH}\",\"component\":\"/dashboard/workspace/index\",\"status\":1,\"meta\":{\"title\":\"E2EEntry\",\"icon\":\"carbon:user\",\"order\":10}}" \
  -o "${MENU_CREATE_RESP}"
MENU_ID="$(python3 - "${MENU_CREATE_RESP}" <<'PY'
import sys, json
obj = json.load(open(sys.argv[1]))
assert obj.get("code") == 0, obj
print(obj["data"])
PY
)"

MENU_CNT="$(mysql_exec "${DB_NAME}" -N -B -e "SELECT COUNT(1) FROM sys_menu WHERE id=${MENU_ID} AND path='${MENU_PATH}';")"
[[ "${MENU_CNT}" == "1" ]] || { echo "Menu not inserted into DB (cnt=${MENU_CNT})" >&2; exit 1; }

curl -fsS -X DELETE "${BASE_URL}/system/menu/${MENU_ID}" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" >/dev/null

MENU_CNT="$(mysql_exec "${DB_NAME}" -N -B -e "SELECT COUNT(1) FROM sys_menu WHERE id=${MENU_ID};")"
[[ "${MENU_CNT}" == "0" ]] || { echo "Menu not deleted from DB (cnt=${MENU_CNT})" >&2; exit 1; }

log "User CRUD (create -> login with default 123456 -> forbidden -> delete)"
USER_NAME="e2e_user_${TS}"
USER_CREATE_RESP="${TMP_DIR}/user_create.json"
curl -fsS -X POST "${BASE_URL}/system/user" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"${USER_NAME}\",\"realName\":\"E2E User\",\"email\":\"${USER_NAME}@example.com\",\"roleIds\":[3],\"status\":1}" \
  -o "${USER_CREATE_RESP}"
USER_ID="$(python3 - "${USER_CREATE_RESP}" <<'PY'
import sys, json
obj = json.load(open(sys.argv[1]))
assert obj.get("code") == 0, obj
print(obj["data"])
PY
)"

PASS_IN_DB="$(mysql_exec "${DB_NAME}" -N -B -e "SELECT password FROM sys_user WHERE id=${USER_ID};")"
[[ "${PASS_IN_DB}" != "123456" ]] || { echo "Password is stored in plaintext (unexpected)" >&2; exit 1; }

USER_LOGIN_RESP="${TMP_DIR}/user_login.json"
curl -fsS -X POST "${BASE_URL}/auth/login" \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"${USER_NAME}\",\"password\":\"123456\"}" \
  -o "${USER_LOGIN_RESP}"
USER_TOKEN="$(python3 - "${USER_LOGIN_RESP}" <<'PY'
import sys, json
obj = json.load(open(sys.argv[1]))
assert obj.get("code") == 0, obj
print(obj["data"]["accessToken"])
PY
)"

http_code="$(curl -s -o /dev/null -w '%{http_code}' \
  "${BASE_URL}/system/user/list?page=1&pageSize=10" \
  -H "Authorization: Bearer ${USER_TOKEN}")"
[[ "${http_code}" == "403" ]] || { echo "Expected 403 for user role but got ${http_code}" >&2; exit 1; }

curl -fsS -X DELETE "${BASE_URL}/system/user/${USER_ID}" \
  -H "Authorization: Bearer ${ADMIN_TOKEN}" >/dev/null

log "Audit log should be written for /system write operations"
AUDIT_CNT="$(mysql_exec "${DB_NAME}" -N -B -e "SELECT COUNT(1) FROM sys_audit_log;")"
[[ "${AUDIT_CNT}" =~ ^[0-9]+$ ]] || { echo "Unexpected audit count: ${AUDIT_CNT}" >&2; exit 1; }
(( AUDIT_CNT > 0 )) || { echo "Expected audit logs but got 0" >&2; exit 1; }

log "E2E smoke passed (db=${DB_NAME})"
