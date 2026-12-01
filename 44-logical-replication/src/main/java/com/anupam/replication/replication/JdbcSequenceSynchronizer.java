package com.anupam.replication.replication;

import com.anupam.replication.routing.Database;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * {@link SequenceSynchronizer} that reads pg_sequences on the departing database and calls setval on the
 * entering one. Needs USAGE or SELECT on the sequences it reads and UPDATE on the sequences it sets.
 */
public class JdbcSequenceSynchronizer implements SequenceSynchronizer {

    private final Map<Database, JdbcClient> clients;
    private final List<String> schemas;
    private final long margin;

    /**
     * Creates the synchronizer.
     *
     * @param clients one JdbcClient per database, each bound directly to that database
     * @param schemas schemas whose sequences are synchronised
     * @param margin  how far above the departing value to set the entering sequence
     */
    public JdbcSequenceSynchronizer(Map<Database, JdbcClient> clients, List<String> schemas, long margin) {
        this.clients = Map.copyOf(clients);
        this.schemas = List.copyOf(schemas);
        this.margin = margin;
    }

    @Override
    public List<SequenceSync> synchronize(Database from, Database to) {
        String placeholders = String.join(",", Collections.nCopies(schemas.size(), "?"));
        // last_value is NULL for a sequence nobody has read yet; nothing to carry over then.
        List<SequenceRow> rows = clients.get(from)
                .sql("SELECT schemaname, sequencename, last_value, max_value FROM pg_sequences "
                        + "WHERE last_value IS NOT NULL AND schemaname IN (" + placeholders + ") "
                        + "ORDER BY schemaname, sequencename")
                .params(new ArrayList<Object>(schemas))
                .query((rs, n) -> new SequenceRow(rs.getString("schemaname"), rs.getString("sequencename"),
                        rs.getLong("last_value"), rs.getLong("max_value")))
                .list();

        List<SequenceSync> result = new ArrayList<>();
        for (SequenceRow row : rows) {
            long value = SequenceSynchronizer.targetValue(row.lastValue(), row.maxValue(), margin);
            clients.get(to)
                    .sql("SELECT setval(format('%I.%I', ?::text, ?::text)::regclass, ?, true)")
                    .param(row.schema()).param(row.name()).param(value)
                    .query(Long.class).single();
            result.add(new SequenceSync(row.schema() + "." + row.name(), row.lastValue(), value));
        }
        return result;
    }

    private record SequenceRow(String schema, String name, long lastValue, long maxValue) {
    }
}
