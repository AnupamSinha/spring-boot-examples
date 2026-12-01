#!/usr/bin/env bash
# Step 2: copy the schema (no data) from the source to the target. Logical replication does not replicate DDL,
# so the target must already contain every published table.
# Prefer the pg_dump binary of the NEWER version (the target's); a newer pg_dump can dump an older server.
# --no-publications and --no-subscriptions keep replication objects out of the dump.
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

copy_schema() {
    PGPASSWORD="${ADMIN_PASSWORD}" pg_dump --schema-only --no-owner --no-privileges \
        --no-publications --no-subscriptions \
        -h "${SOURCE_HOST}" -p "${SOURCE_PORT}" -U "${ADMIN_USER}" -d "${DB_NAME}" \
        | PGPASSWORD="${ADMIN_PASSWORD}" psql -X -q -v ON_ERROR_STOP=1 \
            -h "${TARGET_HOST}" -p "${TARGET_PORT}" -U "${ADMIN_USER}" -d "${DB_NAME}"
}

existing="$(psql_target -At -c "SELECT count(*) FROM pg_tables WHERE schemaname = 'public';")"
if [ "${existing}" != "0" ]; then
    log "Target already has ${existing} table(s) in schema public; skipping the schema load."
    log "Drop them first if you want a clean target. A table that already holds rows makes the initial copy fail."
    exit 0
fi

log "Loading the schema into the target"
copy_schema
log "Tables on the target:"
psql_target -At -c "SELECT tablename FROM pg_tables WHERE schemaname = 'public' ORDER BY 1;"
