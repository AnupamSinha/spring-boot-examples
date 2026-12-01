package com.anupam.replication.routing;

/**
 * The two databases of a migration. SOURCE is the old server that publishes, TARGET is the new server that
 * subscribes.
 */
public enum Database {

    /** The database being migrated away from. */
    SOURCE,

    /** The database being migrated to. */
    TARGET;

    /**
     * Returns the other database.
     *
     * @return TARGET for SOURCE and SOURCE for TARGET
     */
    public Database other() {
        return this == SOURCE ? TARGET : SOURCE;
    }
}
