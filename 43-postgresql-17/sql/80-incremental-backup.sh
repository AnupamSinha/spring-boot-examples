#!/usr/bin/env bash
# PostgreSQL 17: incremental backup with pg_basebackup and pg_combinebackup. Reference only, not run here.
#
# Prerequisite on the server (postgresql.conf, needs wal_level other than minimal):
#   summarize_wal = on
set -euo pipefail

# 1. Full backup. It writes backup_manifest into the target directory.
pg_basebackup -D /backups/full -Fp -Xs -P

# 2. Incremental backup. --incremental (-i) takes the BACKUP MANIFEST of the earlier backup,
#    not backup_label.
pg_basebackup -D /backups/incr1 -Fp -Xs -P --incremental=/backups/full/backup_manifest

# 3. Reconstruct a full backup. List the backups from oldest to newest.
pg_combinebackup /backups/full /backups/incr1 -o /backups/combined

# 4. Optional check of the reconstructed backup.
pg_verifybackup /backups/combined
