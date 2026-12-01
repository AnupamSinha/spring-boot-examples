#!/usr/bin/env bash
# Shared settings and helpers. Sourced by the numbered scripts; not meant to be run directly.
# Defaults match docker-compose.yml. Override any of them from the environment for another setup.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SQL_DIR="${SCRIPT_DIR}/sql"

# Where this machine reaches each server (docker-compose publishes them on these ports).
: "${SOURCE_HOST:=localhost}"
: "${SOURCE_PORT:=5441}"
: "${TARGET_HOST:=localhost}"
: "${TARGET_PORT:=5442}"
: "${DB_NAME:=appdb}"
: "${ADMIN_USER:=postgres}"
: "${ADMIN_PASSWORD:=secret}"

# Where each SERVER reaches the other. Inside the compose network these are the service names.
# CREATE SUBSCRIPTION connects from the target server to the source server, so the source address
# that matters there is the one seen from the target.
: "${SOURCE_HOST_FROM_TARGET:=source}"
: "${SOURCE_PORT_FROM_TARGET:=5432}"
: "${TARGET_HOST_FROM_SOURCE:=target}"
: "${TARGET_PORT_FROM_SOURCE:=5432}"

: "${REPLICATOR_USER:=replicator}"
: "${REPLICATOR_PASSWORD:=replicator_secret}"
: "${APP_ROLE:=app_user}"

# Names used by the SQL files in scripts/sql.
: "${SLOT:=sub_migrate_slot}"
: "${REVERSE_SLOT:=sub_rollback_slot}"

# Seconds to wait for polling steps.
: "${WAIT_TIMEOUT:=300}"
: "${POLL_INTERVAL:=2}"

# Destructive steps only run when EXECUTE=1. Without it they print what they would do.
: "${EXECUTE:=0}"
: "${SEQUENCE_MARGIN:=1000}"
export EXECUTE SEQUENCE_MARGIN

# psql against the source or the target as the admin role. -X skips ~/.psqlrc, ON_ERROR_STOP makes
# a failing statement fail the script.
psql_source() {
    PGPASSWORD="${ADMIN_PASSWORD}" psql -X -q -v ON_ERROR_STOP=1 \
        -h "${SOURCE_HOST}" -p "${SOURCE_PORT}" -U "${ADMIN_USER}" -d "${DB_NAME}" "$@"
}

psql_target() {
    PGPASSWORD="${ADMIN_PASSWORD}" psql -X -q -v ON_ERROR_STOP=1 \
        -h "${TARGET_HOST}" -p "${TARGET_PORT}" -U "${ADMIN_USER}" -d "${DB_NAME}" "$@"
}

# Connection string that the TARGET server uses to reach the SOURCE, and the reverse.
conninfo_target_to_source() {
    printf 'host=%s port=%s dbname=%s user=%s password=%s' \
        "${SOURCE_HOST_FROM_TARGET}" "${SOURCE_PORT_FROM_TARGET}" "${DB_NAME}" \
        "${REPLICATOR_USER}" "${REPLICATOR_PASSWORD}"
}

conninfo_source_to_target() {
    printf 'host=%s port=%s dbname=%s user=%s password=%s' \
        "${TARGET_HOST_FROM_SOURCE}" "${TARGET_PORT_FROM_SOURCE}" "${DB_NAME}" \
        "${REPLICATOR_USER}" "${REPLICATOR_PASSWORD}"
}

log() {
    printf '[%s] %s\n' "$(date +%H:%M:%S)" "$*"
}

# Runs a state-changing command only when EXECUTE=1.
# Usage: run_step "description" command arg...
run_step() {
    local description="$1"
    shift
    if [ "${EXECUTE}" = "1" ]; then
        log "EXECUTE: ${description}"
        "$@"
    else
        log "DRY RUN (set EXECUTE=1 to run): ${description}"
    fi
}

# Polls a command until it prints "t" or the timeout passes.
# Usage: wait_until "description" command arg...
wait_until() {
    local description="$1"
    shift
    local deadline=$(( $(date +%s) + WAIT_TIMEOUT ))
    while true; do
        if [ "$("$@")" = "t" ]; then
            log "done: ${description}"
            return 0
        fi
        if [ "$(date +%s)" -ge "${deadline}" ]; then
            log "TIMEOUT after ${WAIT_TIMEOUT}s waiting for: ${description}"
            return 1
        fi
        sleep "${POLL_INTERVAL}"
    done
}

# Prints "t" when the subscription has tables and all of them are in state 'r', otherwise "f".
all_tables_ready() {
    local row ready total
    row="$(psql_target -At -F ' ' -f "${SQL_DIR}/05-sync-summary.sql")"
    read -r ready total <<<"${row}"
    if [ "${total:-0}" -gt 0 ] && [ "${ready}" = "${total}" ]; then
        echo t
    else
        echo f
    fi
}
