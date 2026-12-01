#!/usr/bin/env bash
# Step 7: sequence catch-up. Logical replication copies the rows of serial/identity columns but NOT the sequences
# behind them, so on the subscriber every sequence still sits at its start value. Without this step the first
# INSERT on the new primary draws id 1 and fails with a duplicate key.
#
# Usage: 07-sync-sequences.sh [forward|reverse]
#   forward (default): read sequence values from the source, set them on the target
#   reverse          : read from the target, set on the source (rollback)
#
# Run it for real only AFTER writes to the departing database have stopped (09-cutover-runbook.sh does that).
# It can be rehearsed earlier: the values are then stale, but the margin (SEQUENCE_MARGIN, default 1000) keeps
# them ahead, and the final run after writes stopped moves them forward again. The script sets absolute values
# (setval), so only run it in the direction of the migration. Without EXECUTE=1 it only prints the statements.
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

direction="${1:-forward}"

case "${direction}" in
    forward) from_psql=psql_source; to_psql=psql_target ;;
    reverse) from_psql=psql_target; to_psql=psql_source ;;
    *) echo "usage: $0 [forward|reverse]" >&2; exit 2 ;;
esac

statements="$(mktemp)"
trap 'rm -f "${statements}"' EXIT

"${from_psql}" -At -v margin="${SEQUENCE_MARGIN}" -f "${SQL_DIR}/07-sequences-generate-setval.sql" > "${statements}"
log "Generated $(wc -l < "${statements}" | tr -d ' ') setval statement(s) (${direction}):"
cat "${statements}"

run_step "apply the setval statements" "${to_psql}" -f "${statements}"
