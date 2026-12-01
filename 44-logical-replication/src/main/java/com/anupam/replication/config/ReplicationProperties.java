package com.anupam.replication.config;

import com.anupam.replication.routing.Database;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the migration lab, bound from {@code app.replication.*}.
 *
 * @param initialActive         database that serves reads and writes at start (SOURCE or TARGET)
 * @param source                connection settings of the source (old) database
 * @param target                connection settings of the target (new) database
 * @param forwardSlot           slot on the SOURCE that the target subscribes with
 * @param reverseSlot           slot on the TARGET that the source subscribes with; blank means switching back is refused
 * @param drainTimeout          how long a switch waits for in-flight writes
 * @param catchUpTimeout        how long a switch waits for the subscriber to confirm the final WAL position
 * @param pollInterval          pause between catch-up checks
 * @param verifyBeforeSwitch    whether a switch compares both databases before changing the active one
 * @param writeMaxWait          how long a write waits for a paused gate before it is rejected
 * @param sequenceMargin        how far above the departing value entering sequences are set
 * @param sequenceSchemas       schemas whose sequences are synchronised
 * @param tables                tables compared by the verification service, {@code schema.table} or {@code table}
 * @param warnUnconfirmedBytes  unconfirmed WAL above this is reported as lagging
 * @param warnRetainedBytes     WAL retained for a slot above this is a warning
 * @param criticalRetainedBytes WAL retained for a slot above this is critical
 */
@ConfigurationProperties(prefix = "app.replication")
public record ReplicationProperties(
        @DefaultValue("SOURCE") Database initialActive,
        Connection source,
        Connection target,
        @DefaultValue("sub_migrate_slot") String forwardSlot,
        @DefaultValue("sub_rollback_slot") String reverseSlot,
        @DefaultValue("10s") Duration drainTimeout,
        @DefaultValue("60s") Duration catchUpTimeout,
        @DefaultValue("500ms") Duration pollInterval,
        @DefaultValue("true") boolean verifyBeforeSwitch,
        @DefaultValue("5s") Duration writeMaxWait,
        @DefaultValue("1000") long sequenceMargin,
        @DefaultValue("public") List<String> sequenceSchemas,
        @DefaultValue({"public.users", "public.products", "public.orders", "public.order_items"}) List<String> tables,
        @DefaultValue("1048576") long warnUnconfirmedBytes,
        @DefaultValue("1073741824") long warnRetainedBytes,
        @DefaultValue("5368709120") long criticalRetainedBytes) {

    /**
     * Connection settings of one database.
     *
     * @param url         JDBC URL
     * @param username    user name
     * @param password    password
     * @param maxPoolSize maximum connections in the pool
     */
    public record Connection(String url, String username, String password, @DefaultValue("10") int maxPoolSize) {
    }
}
