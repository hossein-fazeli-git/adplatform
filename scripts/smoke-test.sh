#!/usr/bin/env bash
# Smoke test for the campaign API using only bash and curl.
#
#   scripts/smoke-test.sh                 start target/adplatform-*.jar, test it, stop it
#   APP_URL=http://localhost:8080 scripts/smoke-test.sh    test an app that is already running
#
# Environment variables:
#   APP_URL      base URL of a running app. When unset, the script starts the jar itself.
#   SMOKE_PORT   port for the jar the script starts (default 18080)
#   JAR          path to the jar (default: the jar in target/)
#   STARTUP_WAIT seconds to wait for the app to answer (default 90)
set -u

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_DIR="$(cd "$SCRIPT_DIR/.." && pwd)"
PORT="${SMOKE_PORT:-18080}"
STARTUP_WAIT="${STARTUP_WAIT:-90}"
BASE_URL="${APP_URL:-}"
APP_PID=""
WORK_DIR="$(mktemp -d /tmp/adplatform-smoke.XXXXXX)"
APP_LOG="$WORK_DIR/app.log"
PASS=0
FAIL=0
STATUS=""
BODY=""

cleanup() {
  if [ -n "$APP_PID" ] && kill -0 "$APP_PID" 2>/dev/null; then
    kill "$APP_PID" 2>/dev/null
    wait "$APP_PID" 2>/dev/null
  fi
  if [ "$FAIL" -eq 0 ]; then rm -rf "$WORK_DIR"; else echo "Logs kept in $WORK_DIR"; fi
}
trap cleanup EXIT

die() { echo "ERROR: $*" >&2; exit 2; }

command -v curl >/dev/null 2>&1 || die "curl is required"

# ---- start the app when no APP_URL was given -------------------------------------------------
if [ -z "$BASE_URL" ]; then
  JAR="${JAR:-$(ls "$PROJECT_DIR"/target/adplatform-*.jar 2>/dev/null | grep -v '\.original$' | head -1)}"
  [ -n "$JAR" ] && [ -f "$JAR" ] || die "jar not found. Run 'mvn -o clean package' first or set JAR=..."
  command -v java >/dev/null 2>&1 || die "java is required"
  BASE_URL="http://localhost:$PORT"
  if curl -s -o /dev/null -m 2 "$BASE_URL/api/campaigns"; then
    die "something already answers on port $PORT. Set SMOKE_PORT to a free port."
  fi
  echo "Starting $JAR on port $PORT ..."
  java -jar "$JAR" --server.port="$PORT" >"$APP_LOG" 2>&1 &
  APP_PID=$!
fi

echo "Waiting for $BASE_URL (up to ${STARTUP_WAIT}s) ..."
ready=0
for _ in $(seq 1 "$STARTUP_WAIT"); do
  if [ -n "$APP_PID" ] && ! kill -0 "$APP_PID" 2>/dev/null; then
    cat "$APP_LOG" >&2
    die "the app exited during startup"
  fi
  code="$(curl -s -o /dev/null -m 2 -w '%{http_code}' "$BASE_URL/api/campaigns" || true)"
  if [ "$code" = "200" ]; then ready=1; break; fi
  sleep 1
done
[ "$ready" -eq 1 ] || die "the app did not answer 200 on /api/campaigns within ${STARTUP_WAIT}s"
echo "App is up."
echo

# ---- helpers -------------------------------------------------------------------------------------
# call METHOD PATH [JSON_BODY]  -> sets STATUS and BODY
call() {
  local method="$1" path="$2" data="${3:-}"
  local out="$WORK_DIR/body.json"
  if [ -n "$data" ]; then
    STATUS="$(curl -s -o "$out" -w '%{http_code}' -X "$method" -H 'Content-Type: application/json' \
      -d "$data" "$BASE_URL$path")"
  else
    STATUS="$(curl -s -o "$out" -w '%{http_code}' -X "$method" "$BASE_URL$path")"
  fi
  BODY="$(cat "$out")"
}

check() { # check DESCRIPTION CONDITION_RESULT(0=ok)
  if [ "$2" -eq 0 ]; then
    echo "  PASS  $1"; PASS=$((PASS + 1))
  else
    echo "  FAIL  $1"; echo "        status=$STATUS body=$BODY"; FAIL=$((FAIL + 1))
  fi
}

expect_status() { # expect_status DESCRIPTION EXPECTED
  [ "$STATUS" = "$2" ]; check "$1 (HTTP $2)" $?
}

expect_body_has() { # expect_body_has DESCRIPTION TEXT
  case "$BODY" in *"$2"*) check "$1" 0 ;; *) check "$1" 1 ;; esac
}

expect_body_lacks() {
  case "$BODY" in *"$2"*) check "$1" 1 ;; *) check "$1" 0 ;; esac
}

json_number() { echo "$BODY" | sed -n "s/.*\"$1\":\([0-9][0-9]*\).*/\1/p" | head -1; }

# ---- scenarios -------------------------------------------------------------------------------------
START="$(date -u +%F)"
END="$(date -u -d '+30 days' +%F 2>/dev/null || date -u -v+30d +%F)"
NAME="Smoke $(date +%s)-$$"
ADVERTISER=9001

new_body() { # new_body NAME
  printf '{"advertiserId":%s,"name":"%s","objective":"TRAFFIC","totalBudget":1000.00,"dailyBudget":50,"currency":"USD","startDate":"%s","endDate":"%s"}' \
    "$ADVERTISER" "$1" "$START" "$END"
}
update_body() { # update_body NAME [VERSION]
  local version=""
  [ -n "${2:-}" ] && version=",\"version\":$2"
  printf '{"name":"%s","objective":"CONVERSIONS","totalBudget":2000.50,"currency":"USD","startDate":"%s","endDate":"%s"%s}' \
    "$1" "$START" "$END" "$version"
}

echo "S-01 create a campaign"
call POST /api/campaigns "$(new_body "$NAME")"
expect_status "create" 201
expect_body_has "status is DRAFT" '"status":"DRAFT"'
expect_body_has "version is 0" '"version":0'
expect_body_has "budget keeps 4 decimals" '"totalBudget":1000.0000'
ID="$(json_number id)"
[ -n "$ID" ]; check "response contains an id ($ID)" $?

echo "S-02 read it back"
call GET "/api/campaigns/$ID"
expect_status "get by id" 200
expect_body_has "name matches" "\"name\":\"$NAME\""

echo "S-03 list contains it"
call GET "/api/campaigns?advertiserId=$ADVERTISER&size=100"
expect_status "list" 200
expect_body_has "list contains the campaign" "\"name\":\"$NAME\""

echo "S-04 invalid and duplicate requests are rejected"
call POST /api/campaigns "$(new_body "")"
expect_status "blank name" 400
expect_body_has "error body has fieldErrors" '"fieldErrors"'
call POST /api/campaigns "$(new_body "$NAME")"
expect_status "duplicate name" 409
call POST /api/campaigns '{ not json'
expect_status "malformed JSON" 400

echo "S-05 update"
call PUT "/api/campaigns/$ID" "$(update_body "$NAME updated" 0)"
expect_status "update" 200
expect_body_has "new name saved" "\"name\":\"$NAME updated\""
expect_body_has "version increased" '"version":1'
call PUT "/api/campaigns/$ID" "$(update_body "$NAME stale" 0)"
expect_status "update with stale version" 409

echo "S-06 status lifecycle"
call PATCH "/api/campaigns/$ID/status" '{"status":"ACTIVE"}'
expect_status "DRAFT -> ACTIVE" 200
call PATCH "/api/campaigns/$ID/status" '{"status":"ACTIVE"}'
expect_status "ACTIVE -> ACTIVE is illegal" 409
call PATCH "/api/campaigns/$ID/status" '{"status":"PAUSED"}'
expect_status "ACTIVE -> PAUSED" 200
call PATCH "/api/campaigns/$ID/status" '{"status":"ENDED"}'
expect_status "PAUSED -> ENDED" 200
call PUT "/api/campaigns/$ID" "$(update_body "$NAME after end")"
expect_status "ended campaign cannot be edited" 409

echo "S-07 delete"
call DELETE "/api/campaigns/$ID"
expect_status "delete" 204
call GET "/api/campaigns/$ID"
expect_status "get after delete" 404
call DELETE "/api/campaigns/$ID"
expect_status "second delete" 404
call GET "/api/campaigns?advertiserId=$ADVERTISER&size=100"
expect_body_lacks "deleted campaign is not listed" "\"name\":\"$NAME"

echo
echo "Result: $PASS passed, $FAIL failed"
[ "$FAIL" -eq 0 ]
