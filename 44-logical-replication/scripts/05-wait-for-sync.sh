#!/usr/bin/env bash
# Step 5: wait until every table of the subscription is in state 'r' (ready, normal replication).
# Exits non-zero on timeout (WAIT_TIMEOUT seconds, default 300).
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

wait_until "all tables in state 'r'" all_tables_ready
psql_target -f "${SQL_DIR}/05-sync-state.sql"
