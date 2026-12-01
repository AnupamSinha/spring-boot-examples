#!/usr/bin/env bash
# Step 8: compare row counts and per-table checksums between source and target. Exit 0 only if both match.
# The comparison is only meaningful while no writes reach either database (or after catch-up during the
# cutover). Run it during rehearsal to see how far apart the two sides are while replication is running.
# Caveat: the checksum hashes the row's text form, so a target whose column ORDER differs reports a mismatch
# even if the data is the same. Tables are discovered from the catalog (schema public).
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

tmp="$(mktemp -d)"
trap 'rm -rf "${tmp}"' EXIT

status=0
for check in row-counts checksums; do
    psql_source -At -f "${SQL_DIR}/08-${check}.sql" > "${tmp}/source-${check}.txt"
    psql_target -At -f "${SQL_DIR}/08-${check}.sql" > "${tmp}/target-${check}.txt"
    if diff -u "${tmp}/source-${check}.txt" "${tmp}/target-${check}.txt" > "${tmp}/${check}.diff"; then
        log "MATCH: ${check}"
        cat "${tmp}/source-${check}.txt"
    else
        log "MISMATCH: ${check} (--- source, +++ target)"
        cat "${tmp}/${check}.diff"
        status=1
    fi
done
exit "${status}"
