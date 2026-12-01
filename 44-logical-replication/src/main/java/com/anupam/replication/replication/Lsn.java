package com.anupam.replication.replication;

/**
 * A PostgreSQL write-ahead log position (pg_lsn), kept as a 64-bit number. The text form is two hexadecimal
 * numbers separated by a slash, for example {@code 0/16B3748}.
 *
 * @param value the position as an unsigned 64-bit number
 */
public record Lsn(long value) implements Comparable<Lsn> {

    /**
     * Parses the text form of a pg_lsn.
     *
     * @param text for example {@code 16/B374D848}
     * @return the position
     * @throws IllegalArgumentException if the text is not a valid pg_lsn
     */
    public static Lsn parse(String text) {
        if (text == null) {
            throw new IllegalArgumentException("LSN is null");
        }
        int slash = text.indexOf('/');
        if (slash <= 0 || slash == text.length() - 1) {
            throw new IllegalArgumentException("Not a valid LSN: " + text);
        }
        try {
            long high = Long.parseUnsignedLong(text.substring(0, slash), 16);
            long low = Long.parseUnsignedLong(text.substring(slash + 1), 16);
            if (high > 0xFFFFFFFFL || low > 0xFFFFFFFFL) {
                throw new IllegalArgumentException("Not a valid LSN: " + text);
            }
            return new Lsn((high << 32) | low);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Not a valid LSN: " + text, e);
        }
    }

    /**
     * Returns how many bytes of WAL lie between two positions.
     *
     * @param later   the later position
     * @param earlier the earlier position
     * @return later minus earlier, or 0 when later is not after earlier
     */
    public static long bytesBetween(Lsn later, Lsn earlier) {
        if (later.compareTo(earlier) <= 0) {
            return 0L;
        }
        return later.value - earlier.value;
    }

    @Override
    public int compareTo(Lsn other) {
        return Long.compareUnsigned(value, other.value);
    }

    @Override
    @com.fasterxml.jackson.annotation.JsonValue
    public String toString() {
        return Long.toHexString(value >>> 32).toUpperCase(java.util.Locale.ROOT) + "/"
                + Long.toHexString(value & 0xFFFFFFFFL).toUpperCase(java.util.Locale.ROOT);
    }
}
