#!/usr/bin/env bash
# Step 1: read-only checks on both servers. Fix anything it flags before creating the publication.
#   - wal_level must be 'logical' on the source (changing it needs a restart)
#   - tables without a usable replica identity make UPDATE/DELETE FAIL ON THE SOURCE once published
#   - unlogged tables and large objects cannot be replicated
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

log "Source checks"
psql_source -f "${SQL_DIR}/01-source-prerequisites.sql"

log "Target checks"
psql_target -f "${SQL_DIR}/01-target-prerequisites.sql"

wal_level="$(psql_source -At -c 'SHOW wal_level;')"
if [ "${wal_level}" != "logical" ]; then
    log "FAIL: wal_level on the source is '${wal_level}', it must be 'logical' (restart required)."
    exit 1
fi
log "OK: wal_level = logical"
