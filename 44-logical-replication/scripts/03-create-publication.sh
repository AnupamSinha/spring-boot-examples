#!/usr/bin/env bash
# Step 3: create the publication on the source. Needs CREATE on the database and ownership of the tables.
source "$(dirname "${BASH_SOURCE[0]}")/00-env.sh"

log "Creating publication pub_migrate on the source"
psql_source -f "${SQL_DIR}/03-create-publication.sql"
psql_source -c "SELECT pubname, pubinsert, pubupdate, pubdelete, pubtruncate FROM pg_publication;"
psql_source -c "SELECT pubname, schemaname, tablename FROM pg_publication_tables ORDER BY 1, 2, 3;"
