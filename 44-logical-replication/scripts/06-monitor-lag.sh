#!/usr/bin/env bash
# Step 6: lag and WAL-retention report from both sides. Run it repeatedly (or with WATCH=5 to repeat every 5 s).
# What to look at:
#   source, retained_wal / wal_status : WAL kept for the slot. Growth with active = f means the subscriber is gone.
#   source, unconfirmed_bytes         : what the subscriber has not confirmed yet
#   target, pg_stat_subscription      : the workers and the positions they reported
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

report() {
    log "SOURCE: slots and walsenders"
    psql_source -f "${SQL_DIR}/06-lag-source.sql"
    log "TARGET: subscription workers"
    psql_target -f "${SQL_DIR}/06-lag-target.sql"
}

if [ -n "${WATCH:-}" ]; then
    while true; do
        report
        sleep "${WATCH}"
    done
else
    report
fi
