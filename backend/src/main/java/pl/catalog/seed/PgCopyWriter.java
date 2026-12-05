package pl.catalog.seed;

import org.postgresql.PGConnection;
import org.postgresql.copy.CopyIn;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Streams rows into a table with PostgreSQL COPY (text format), flushing a bounded buffer.
 *
 * <p>COPY is roughly an order of magnitude faster than batched INSERTs for millions of rows, and streaming
 * keeps memory flat regardless of how many rows are generated.
 */
final class PgCopyWriter implements AutoCloseable {

    private static final int FLUSH_THRESHOLD = 1 << 20;

    private final CopyIn copyIn;
    private final StringBuilder buffer = new StringBuilder(FLUSH_THRESHOLD + 4096);
    private long rows;

    PgCopyWriter(Connection connection, String table, String... columns) throws SQLException {
        String sql = "COPY " + table + " (" + String.join(", ", columns) + ") FROM STDIN";
        this.copyIn = connection.unwrap(PGConnection.class).getCopyAPI().copyIn(sql);
    }

    void row(Object... values) throws SQLException {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) {
                buffer.append('\t');
            }
            appendValue(values[i]);
        }
        buffer.append('\n');
        rows++;
        if (buffer.length() >= FLUSH_THRESHOLD) {
            flush();
        }
    }

    long rows() {
        return rows;
    }

    @Override
    public void close() throws SQLException {
        flush();
        copyIn.endCopy();
    }

    private void appendValue(Object value) {
        if (value == null) {
            buffer.append("\\N");
            return;
        }
        String text = value.toString();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '\\' -> buffer.append("\\\\");
                case '\t' -> buffer.append("\\t");
                case '\n' -> buffer.append("\\n");
                case '\r' -> buffer.append("\\r");
                default -> buffer.append(c);
            }
        }
    }

    private void flush() throws SQLException {
        if (!buffer.isEmpty()) {
            byte[] bytes = buffer.toString().getBytes(StandardCharsets.UTF_8);
            copyIn.writeToCopy(bytes, 0, bytes.length);
            buffer.setLength(0);
        }
    }
}
