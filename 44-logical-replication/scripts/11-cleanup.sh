#!/usr/bin/env bash
# Step 11: cleanup after the migration is accepted (or after a rollback). Dry run by default; EXECUTE=1 runs it.
# A reverse subscription that is left running keeps a slot on the target that retains WAL for a database
# nobody uses any more, so drop it before the old source is shut down.
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

drop_reverse_subscription_if_present() {
    local present
    present="$(psql_source -At -c "SELECT count(*) FROM pg_subscription WHERE subname = 'sub_rollback';")"
    if [ "${present}" != "0" ]; then
        psql_source -f "${SQL_DIR}/10-drop-reverse-subscription.sql"
    else
        log "no sub_rollback on the source"
    fi
}

drop_publications() {
    psql_source -f "${SQL_DIR}/11-drop-publications.sql"
    psql_target -f "${SQL_DIR}/11-drop-publications.sql"
}

log "Mode: $([ "${EXECUTE}" = "1" ] && echo EXECUTE || echo 'DRY RUN, nothing is changed')"
run_step "drop sub_rollback on the source if it exists" drop_reverse_subscription_if_present
run_step "drop pub_migrate / pub_rollback if they exist" drop_publications

log "Remaining slots on each side (an inactive logical slot keeps WAL):"
psql_source -c "SELECT slot_name, active, wal_status FROM pg_replication_slots;"
psql_target -c "SELECT slot_name, active, wal_status FROM pg_replication_slots;"
