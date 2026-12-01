package com.anupam.pg17.bulk;

/**
 * Loads CSV text into {@code import_orders}.
 */
public interface CsvBulkLoader {

    /**
     * Loads the CSV, whose first line is a header.
     *
     * @param csv CSV text including the header line
     * @return rows loaded and server notices
     * @throws BulkLoadException if PostgreSQL rejects the load
     */
    ImportResult load(String csv);
}
