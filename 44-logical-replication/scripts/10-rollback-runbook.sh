#!/usr/bin/env bash
# Step 10: rollback runbook, target -> source, database-level. Dry run by default; EXECUTE=1 runs it.
# Valid only if 09-cutover-runbook.sh completed step 8 (reverse replication existed BEFORE the target took writes).
# If the reverse subscription was created later, every write made in between is missing on the old database and
# this runbook cannot recover it.
#
#   1. preflight          the reverse slot exists on the target and is active
#   2. block writes       on the TARGET (the new primary)
#   3. capture the LSN    on the target
#   4. wait for catch-up  the reverse slot confirms that LSN, the old database has every write
#   5. sequences          setval on the source from the target's values
#   6. verify             must match, otherwise STOP
#   7. drop reverse sub   old source stops following the target
#   8. allow writes       on the source again
#   9. repoint the app    to the source (manual)
# Afterwards the migration is not running any more: to try again, start from a fresh target (step 2).
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

SCRIPTS="${SCRIPT_DIR}"
stop_lsn=""

reverse_slot_active() {
    psql_target -At -c "SELECT coalesce(active, false) FROM pg_replication_slots WHERE slot_name = '${REVERSE_SLOT}';" \
        | grep -q '^t$' && echo t || echo f
}

block_target_writes() {
    psql_target -v app_role="${APP_ROLE}" -f "${SQL_DIR}/09-block-writes.sql"
}

caught_up() {
    psql_target -At -v slot="${REVERSE_SLOT}" -v target_lsn="${stop_lsn}" -f "${SQL_DIR}/09-wait-caught-up.sql"
}

wait_caught_up() {
    wait_until "slot ${REVERSE_SLOT} confirmed WAL up to ${stop_lsn}" caught_up
}

verify_or_stop() {
    if ! "${SCRIPTS}/08-verify.sh"; then
        log "STOP: the databases differ. Writes are still blocked on the target."
        exit 1
    fi
}

drop_reverse_subscription() {
    psql_source -f "${SQL_DIR}/10-drop-reverse-subscription.sql"
}

allow_source_writes() {
    psql_source -v app_role="${APP_ROLE}" -f "${SQL_DIR}/10-allow-writes.sql"
}

log "Mode: $([ "${EXECUTE}" = "1" ] && echo EXECUTE || echo 'DRY RUN, nothing is changed')"

log "1/9 Preflight"
if [ "$(reverse_slot_active)" != "t" ]; then
    log "STOP: slot ${REVERSE_SLOT} is not active on the target. Reverse replication is not running."
    exit 1
fi

log "2/9 Block writes on the target"
run_step "revoke write privileges from ${APP_ROLE} on the target and terminate its sessions" block_target_writes

log "3/9 Capture the target WAL position"
stop_lsn="$(psql_target -At -c 'SELECT pg_current_wal_lsn();')"
log "pg_current_wal_lsn() = ${stop_lsn}"

log "4/9 Wait for the old database to confirm that position"
run_step "wait for catch-up" wait_caught_up

log "5/9 Sequences (target -> source)"
"${SCRIPTS}/07-sync-sequences.sh" reverse

log "6/9 Verify"
run_step "row counts and checksums" verify_or_stop

log "7/9 Drop the reverse subscription"
run_step "ALTER SUBSCRIPTION sub_rollback DISABLE; DROP SUBSCRIPTION sub_rollback" drop_reverse_subscription

log "8/9 Allow writes on the source"
run_step "grant write privileges back to ${APP_ROLE} on the source" allow_source_writes

log "9/9 Repoint the application to the source (restart with the source URL, or --app.replication.initial-active=SOURCE)."
