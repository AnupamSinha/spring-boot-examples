package com.anupam.replication.routing;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class RoutingDataSourceTest {

    /** A DataSource that only has a name; it never hands out connections. */
    private record Named(String name) implements DataSource {
        @Override public Connection getConnection() throws SQLException { throw new SQLException(name); }
        @Override public Connection getConnection(String u, String p) throws SQLException { throw new SQLException(name); }
        @Override public PrintWriter getLogWriter() { return null; }
        @Override public void setLogWriter(PrintWriter out) { }
        @Override public void setLoginTimeout(int seconds) { }
        @Override public int getLoginTimeout() { return 0; }
        @Override public Logger getParentLogger() throws SQLFeatureNotSupportedException { throw new SQLFeatureNotSupportedException(); }
        @Override public <T> T unwrap(Class<T> iface) throws SQLException { throw new SQLException("not a wrapper"); }
        @Override public boolean isWrapperFor(Class<?> iface) { return false; }
    }

    private final AtomicReference<Database> active = new AtomicReference<>(Database.SOURCE);
    private final RoutingDataSource routing =
            new RoutingDataSource(new Named("source"), new Named("target"), active::get);

    @Test
    void unpinnedCallersFollowTheActiveDatabase() {
        assertThat(routing.determineCurrentLookupKey()).isEqualTo(Database.SOURCE);

        active.set(Database.TARGET);

        assertThat(routing.determineCurrentLookupKey()).isEqualTo(Database.TARGET);
    }

    @Test
    void aPinnedThreadKeepsItsDatabaseEvenWhenTheActiveOneChanges() {
        DatabaseContext.callOn(Database.SOURCE, () -> {
            active.set(Database.TARGET);
            assertThat(routing.determineCurrentLookupKey()).isEqualTo(Database.SOURCE);
            return null;
        });

        assertThat(routing.determineCurrentLookupKey()).isEqualTo(Database.TARGET);
    }

    @Test
    void connectionsComeFromThePinnedDataSource() {
        active.set(Database.TARGET);

        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                        DatabaseContext.callOn(Database.SOURCE, () -> {
                            try {
                                return routing.getConnection();
                            } catch (SQLException e) {
                                throw new IllegalStateException(e.getMessage(), e);
                            }
                        }))
                .hasMessage("source");
        org.assertj.core.api.Assertions.assertThatThrownBy(routing::getConnection).hasMessage("target");
    }

    @Test
    void pinsNestAndAreRestored() {
        DatabaseContext.callOn(Database.SOURCE, () -> {
            DatabaseContext.callOn(Database.TARGET, () -> {
                assertThat(DatabaseContext.pinned()).contains(Database.TARGET);
                return null;
            });
            assertThat(DatabaseContext.pinned()).contains(Database.SOURCE);
            return null;
        });

        assertThat(DatabaseContext.pinned()).isEmpty();
    }

    @Test
    void thePinIsRemovedEvenWhenTheWorkThrows() {
        try {
            DatabaseContext.callOn(Database.SOURCE, () -> {
                throw new IllegalStateException("boom");
            });
        } catch (IllegalStateException expected) {
            // expected
        }

        assertThat(DatabaseContext.pinned()).isEmpty();
    }
}
