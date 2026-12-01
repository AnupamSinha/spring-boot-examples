package com.anupam.replication.config;

import com.anupam.replication.cutover.CutoverCoordinator;
import com.anupam.replication.cutover.CutoverEndpoint;
import com.anupam.replication.cutover.CutoverSettings;
import com.anupam.replication.cutover.CutoverStateMachine;
import com.anupam.replication.cutover.Sleeper;
import com.anupam.replication.cutover.WriteExecutor;
import com.anupam.replication.cutover.WriteGate;
import com.anupam.replication.replication.JdbcReplicationProbe;
import com.anupam.replication.replication.JdbcSequenceSynchronizer;
import com.anupam.replication.replication.LagInterpreter;
import com.anupam.replication.replication.LagService;
import com.anupam.replication.replication.LagThresholds;
import com.anupam.replication.replication.ReplicationProbe;
import com.anupam.replication.replication.SequenceSynchronizer;
import com.anupam.replication.routing.Database;
import com.anupam.replication.routing.RoutingDataSource;
import com.anupam.replication.verify.JdbcTableDigestReader;
import com.anupam.replication.verify.TableSpec;
import com.anupam.replication.verify.VerificationService;
import com.zaxxer.hikari.HikariDataSource;
import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jdbc.DataSourceBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Wires the two pools, the routing DataSource, the write gate and the cutover machinery. The pools connect
 * lazily, so the application starts even when a database is down.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ReplicationProperties.class)
public class ReplicationConfig {

    /**
     * Pool for the source database.
     *
     * @param properties lab settings
     * @return the pool
     */
    @Bean
    public HikariDataSource sourceDataSource(ReplicationProperties properties) {
        return pool(properties.source(), "source-pool");
    }

    /**
     * Pool for the target database.
     *
     * @param properties lab settings
     * @return the pool
     */
    @Bean
    public HikariDataSource targetDataSource(ReplicationProperties properties) {
        return pool(properties.target(), "target-pool");
    }

    /**
     * The DataSource the application uses. Writes inside the write gate are pinned to one database; reads
     * follow the active database.
     *
     * @param source the source pool
     * @param target the target pool
     * @param gate   owner of the active database
     * @return the routing DataSource
     */
    @Bean
    @Primary
    public DataSource routingDataSource(@Qualifier("sourceDataSource") DataSource source,
                                        @Qualifier("targetDataSource") DataSource target, WriteGate gate) {
        return new RoutingDataSource(source, target, gate::active);
    }

    /**
     * The write gate, which owns the active database.
     *
     * @param properties lab settings
     * @return an open gate on the configured initial database
     */
    @Bean
    public WriteGate writeGate(ReplicationProperties properties) {
        return new WriteGate(properties.initialActive());
    }

    /**
     * The state machine of a switch.
     *
     * @param properties lab settings
     * @return a machine in STEADY on the configured initial database
     */
    @Bean
    public CutoverStateMachine cutoverStateMachine(ReplicationProperties properties) {
        return new CutoverStateMachine(properties.initialActive());
    }

    /**
     * Runs application writes through the gate.
     *
     * @param gate       the write gate
     * @param properties lab settings
     * @return the executor
     */
    @Bean
    public WriteExecutor writeExecutor(WriteGate gate, ReplicationProperties properties) {
        return new WriteExecutor(gate, properties.writeMaxWait());
    }

    /**
     * Reads slots and WAL positions from either database.
     *
     * @param source the source pool
     * @param target the target pool
     * @return the probe
     */
    @Bean
    public ReplicationProbe replicationProbe(@Qualifier("sourceDataSource") DataSource source,
                                             @Qualifier("targetDataSource") DataSource target) {
        return new JdbcReplicationProbe(clients(source, target));
    }

    /**
     * Moves sequence positions between the databases.
     *
     * @param source     the source pool
     * @param target     the target pool
     * @param properties lab settings
     * @return the synchronizer
     */
    @Bean
    public SequenceSynchronizer sequenceSynchronizer(@Qualifier("sourceDataSource") DataSource source,
                                                     @Qualifier("targetDataSource") DataSource target,
                                                     ReplicationProperties properties) {
        return new JdbcSequenceSynchronizer(clients(source, target), properties.sequenceSchemas(),
                properties.sequenceMargin());
    }

    /**
     * Compares the configured tables on both databases.
     *
     * @param source     the source pool
     * @param target     the target pool
     * @param properties lab settings
     * @return the verification service
     */
    @Bean
    public VerificationService verificationService(@Qualifier("sourceDataSource") DataSource source,
                                                   @Qualifier("targetDataSource") DataSource target,
                                                   ReplicationProperties properties) {
        List<TableSpec> tables = properties.tables().stream().map(TableSpec::parse).toList();
        return new VerificationService(new JdbcTableDigestReader(source), new JdbcTableDigestReader(target), tables);
    }

    /**
     * Judges slot readings.
     *
     * @param properties lab settings
     * @return the interpreter
     */
    @Bean
    public LagInterpreter lagInterpreter(ReplicationProperties properties) {
        return new LagInterpreter(new LagThresholds(properties.warnUnconfirmedBytes(),
                properties.warnRetainedBytes(), properties.criticalRetainedBytes()));
    }

    /**
     * Builds lag reports.
     *
     * @param probe       reads the publisher
     * @param interpreter judges the reading
     * @return the service
     */
    @Bean
    public LagService lagService(ReplicationProbe probe, LagInterpreter interpreter) {
        return new LagService(probe, interpreter);
    }

    /**
     * Settings of the switch procedure.
     *
     * @param properties lab settings
     * @return the settings
     */
    @Bean
    public CutoverSettings cutoverSettings(ReplicationProperties properties) {
        return new CutoverSettings(properties.drainTimeout(), properties.catchUpTimeout(), properties.pollInterval(),
                properties.verifyBeforeSwitch(), properties.forwardSlot(), properties.reverseSlot());
    }

    /**
     * Performs the switch.
     *
     * @param gate         the write gate
     * @param machine      the state machine
     * @param probe        reads the publisher
     * @param sequences    synchronises sequences
     * @param verification compares the databases
     * @param interpreter  judges slot health
     * @param settings     switch settings
     * @return the coordinator
     */
    @Bean
    public CutoverCoordinator cutoverCoordinator(WriteGate gate, CutoverStateMachine machine, ReplicationProbe probe,
                                                 SequenceSynchronizer sequences, VerificationService verification,
                                                 LagInterpreter interpreter, CutoverSettings settings) {
        return new CutoverCoordinator(gate, machine, probe, sequences, verification, interpreter, settings,
                Clock.systemUTC(), Sleeper.SYSTEM);
    }

    /**
     * The actuator endpoint {@code /actuator/cutover}.
     *
     * @param coordinator performs the switch
     * @return the endpoint
     */
    @Bean
    public CutoverEndpoint cutoverEndpoint(CutoverCoordinator coordinator) {
        return new CutoverEndpoint(coordinator);
    }

    private static HikariDataSource pool(ReplicationProperties.Connection connection, String poolName) {
        HikariDataSource dataSource = DataSourceBuilder.create().type(HikariDataSource.class)
                .url(connection.url()).username(connection.username()).password(connection.password()).build();
        dataSource.setMaximumPoolSize(connection.maxPoolSize());
        dataSource.setPoolName(poolName);
        return dataSource;
    }

    private static Map<Database, JdbcClient> clients(DataSource source, DataSource target) {
        Map<Database, JdbcClient> clients = new EnumMap<>(Database.class);
        clients.put(Database.SOURCE, JdbcClient.create(source));
        clients.put(Database.TARGET, JdbcClient.create(target));
        return clients;
    }
}
