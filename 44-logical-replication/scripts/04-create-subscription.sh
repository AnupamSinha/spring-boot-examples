#!/usr/bin/env bash
# Step 4: create the subscription on the target. This creates the replication slot on the source and starts the
# initial COPY of every published table. From this moment the source retains WAL for the slot: if the target
# stops consuming, that WAL piles up on the source disk (see 06-monitor-lag.sh and max_slot_wal_keep_size).
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

log "Creating subscription sub_migrate on the target"
psql_target -v conninfo="$(conninfo_target_to_source)" -f "${SQL_DIR}/04-create-subscription.sql"
psql_target -c "SELECT subname, subenabled, subslotname, subpublications FROM pg_subscription;"
log "Next: ./05-wait-for-sync.sh"
