#!/usr/bin/env bash
# Step 9: cutover runbook, source -> target, database-level. Dry run by default; EXECUTE=1 runs it.
#
# Order matters:
#   1. preflight          every table ready, lag report
#   2. block writes       REVOKE + terminate application sessions on the source
#   3. capture the LSN    the end of the WAL once nothing can write any more
#   4. wait for catch-up  the slot's confirmed_flush_lsn reaches that LSN
#   5. sequences          setval on the target from the source's values
#   6. verify             row counts and checksums must match, otherwise STOP (the script exits)
#   7. drop forward sub   target stops following the source (and the slot on the source is dropped)
#   8. reverse replication  publication on the target, subscription on the source, BEFORE any write reaches the
#                           target: changes made earlier would never flow back, so a rollback would lose them
#   9. repoint the app    manual (restart with the target URL) or the app's /actuator/cutover endpoint
#  10. post-checks
#
# Writes are blocked from step 2 until the application writes to the target in step 9: that window is the
# downtime. Rollback after step 7 is 10-rollback-runbook.sh. Before step 7, abort with 10-allow-writes.sql.
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

SCRIPTS="${SCRIPT_DIR}"
stop_lsn=""

block_writes() {
    psql_source -v app_role="${APP_ROLE}" -f "${SQL_DIR}/09-block-writes.sql"
}

caught_up() {
    psql_source -At -v slot="${SLOT}" -v target_lsn="${stop_lsn}" -f "${SQL_DIR}/09-wait-caught-up.sql"
}

wait_caught_up() {
    wait_until "slot ${SLOT} confirmed WAL up to ${stop_lsn}" caught_up
}

verify_or_stop() {
    if ! "${SCRIPTS}/08-verify.sh"; then
        log "STOP: source and target differ. Writes are still blocked on the source."
        log "To abort the cutover: psql_source -v app_role=${APP_ROLE} -f sql/10-allow-writes.sql"
        exit 1
    fi
}

drop_forward_subscription() {
    psql_target -f "${SQL_DIR}/09-drop-forward-subscription.sql"
}

create_reverse_replication() {
    psql_target -f "${SQL_DIR}/09-reverse-publication.sql"
    psql_source -v conninfo="$(conninfo_source_to_target)" -f "${SQL_DIR}/09-reverse-subscription.sql"
}

log "Mode: $([ "${EXECUTE}" = "1" ] && echo EXECUTE || echo 'DRY RUN, nothing is changed')"

log "1/10 Preflight"
if [ "$(all_tables_ready)" != "t" ]; then
    log "STOP: not every table is in state 'r'. Run 05-wait-for-sync.sh."
    exit 1
fi
"${SCRIPTS}/06-monitor-lag.sh"

log "2/10 Block writes on the source (role ${APP_ROLE})"
run_step "revoke INSERT/UPDATE/DELETE from ${APP_ROLE} and terminate its sessions on the source" block_writes

log "3/10 Capture the source WAL position"
stop_lsn="$(psql_source -At -c 'SELECT pg_current_wal_lsn();')"
log "pg_current_wal_lsn() = ${stop_lsn}$([ "${EXECUTE}" = "1" ] || echo ' (dry run: writes are not blocked, so this value is not final)')"

log "4/10 Wait for the subscriber to confirm that position"
run_step "wait for catch-up" wait_caught_up

log "5/10 Sequences"
"${SCRIPTS}/07-sync-sequences.sh" forward

log "6/10 Verify"
run_step "row counts and checksums" verify_or_stop

log "7/10 Drop the forward subscription"
run_step "ALTER SUBSCRIPTION sub_migrate DISABLE; DROP SUBSCRIPTION sub_migrate" drop_forward_subscription

log "8/10 Reverse replication (target -> source) for rollback"
run_step "create pub_rollback on the target and sub_rollback on the source" create_reverse_replication

log "9/10 Repoint the application to the target"
log "   Spring Boot: start it with --app.replication.initial-active=TARGET, or edit the datasource URL and restart."
log "   The target role ${APP_ROLE} already has write privileges (default privileges set at init)."

log "10/10 Post-checks"
log "   ./06-monitor-lag.sh (the reverse slot ${REVERSE_SLOT} lives on the TARGET and must be active)"
log "   Keep the old source, with writes blocked, until you are sure you will not roll back."
log "   Rollback: ./10-rollback-runbook.sh    Cleanup: ./11-cleanup.sh"
