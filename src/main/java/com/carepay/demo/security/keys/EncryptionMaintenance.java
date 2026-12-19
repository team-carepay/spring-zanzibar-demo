package com.carepay.demo.security.keys;

import java.security.Key;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.carepay.demo.security.EncryptionUtils;
import com.carepay.demo.security.HibernateEncryptionListener;
import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.persister.entity.AbstractEntityPersister;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.ReflectionUtils;

/**
 * Keeps stored encryption material up to date, for every entity with an {@code @EncryptionKey} field.
 * <p>
 * The first byte of the stored data key is the master key version, so the database can tell which rows are outdated
 * without unwrapping them: {@link #run()} only fetches rows whose version differs from the current one. Those rows get
 * a brand new data key, their encrypted values are re-encrypted with it and their hashes are recomputed (with the
 * current blind-index key). Every batch runs in its own transaction.
 * <p>
 * Works on plain SQL, so it needs a single column id. Rows are not locked: run it while no other writer changes the
 * same rows, e.g. at startup.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EncryptionMaintenance {
    private final EntityManagerFactory entityManagerFactory; // mapping metadata: which tables/columns are encrypted
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final KeyEnvelope keyEnvelope;
    private final BlindIndex blindIndex;
    private final EncryptionProperties properties;

    /*
     * Identifiers (tables, columns) cannot be JDBC parameters. They come from Hibernate's mapping metadata, never from
     * user input, and are validated against a strict pattern before being substituted into these fixed templates.
     * Every value is bound as a parameter.
     */
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_][A-Za-z0-9_$]*(\\.[A-Za-z_][A-Za-z0-9_$]*)?");
    /** The first byte of the key column is the master key version: only fetch rows that are not on the current one. */
    private static final String SELECT_OUTDATED = "select %s from %s where substr(%s, 1, 1) <> ?";

    /** Layout of the select list: id, data key, then the encrypted columns of every encrypted field. */
    private static final int COLUMN_ID = 1;
    private static final int COLUMN_KEY = 2;
    private static final int COLUMN_FIRST_ENCRYPTED = 3;


    private static String identifier(final String value) {
        if (!IDENTIFIER.matcher(value).matches()) {
            throw new IllegalStateException("Unsupported table/column name for encryption maintenance: " + value);
        }
        return value;
    }

    private record EncryptedColumns(String encrypted, String hash) {
        EncryptedColumns {
            identifier(encrypted);
            identifier(hash);
        }
    }

    private record Table(String name, String idColumn, String keyColumn, List<EncryptedColumns> fields) {
        Table {
            identifier(name);
            identifier(idColumn);
            identifier(keyColumn);
        }

        String columns() {
            return Stream.concat(Stream.of(idColumn, keyColumn), fields.stream().map(EncryptedColumns::encrypted))
                    .collect(Collectors.joining(", "));
        }

        String selectOutdated() {
            return SELECT_OUTDATED.formatted(columns(), name, keyColumn);
        }

        String updateStatement() {
            StringBuilder sb = new StringBuilder("UPDATE " + name + " SET ");
            for (EncryptedColumns col: fields) {
                sb.append(col.encrypted).append("=?,").append(col.hash).append("=?,");
            }
            return sb.append(keyColumn).append("=? WHERE ").append(idColumn).append("=?").toString();
        }
    }

    /** Every entity table that has an {@code @EncryptionKey} field. */
    private List<Table> tables() {
        return entityManagerFactory.unwrap(SessionFactoryImplementor.class).getMappingMetamodel().streamEntityDescriptors()
                .filter(AbstractEntityPersister.class::isInstance)
                .map(AbstractEntityPersister.class::cast)
                .filter(persister -> HibernateEncryptionListener.keyField(persister.getMappedClass()) != null)
                .map(EncryptionMaintenance::toTable)
                .toList();
    }

    private static Table toTable(final AbstractEntityPersister persister) {
        final String keyProperty = HibernateEncryptionListener.keyField(persister.getMappedClass()).getName();
        return new Table(persister.getTableName(), persister.getIdentifierColumnNames()[0], column(persister, keyProperty), encryptedColumns(persister));
    }

    /** The (encrypted, hash) columns of every {@code EncryptedString} field of the entity. */
    private static List<EncryptedColumns> encryptedColumns(final AbstractEntityPersister persister) {
        final List<EncryptedColumns> columns = new ArrayList<>();
        ReflectionUtils.doWithFields(persister.getMappedClass(),
                field -> columns.add(new EncryptedColumns(column(persister, field.getName() + ".encrypted"), column(persister, field.getName() + ".hash"))),
                HibernateEncryptionListener::isFieldEncrypted);
        return columns;
    }

    private static String column(final AbstractEntityPersister persister, final String property) {
        return persister.getPropertyColumnNames(property)[0];
    }

    /**
     * Re-encrypts, with a new data key, every row that is not on the current master key version.
     * <p>
     * A row that cannot be processed (e.g. corrupt data, unknown master key version) is logged and skipped; the run
     * continues with the next row. A table is finished when a batch updates nothing: no rows are left, or all failed.
     */
    public void run() {
        final byte[] currentVersion = {(byte) keyEnvelope.currentVersion()};
        tables().forEach(table -> reencryptTable(table, currentVersion));
    }

    /** One transaction per batch, until a batch has nothing (more) to update. */
    @SuppressWarnings("DataFlowIssue") // execute() is only null when the callback returns null; reencryptBatch returns an int
    private void reencryptTable(final Table table, final byte[] currentVersion) {
        final Set<Long> failedIds = new LinkedHashSet<>(); // a failed row is fetched again by the next batch: log and count it once
        long reencrypted = 0;
        int updated;
        do {
            updated = transactionTemplate.execute(status -> reencryptBatch(table, currentVersion, failedIds));
            reencrypted += updated;
        } while (updated > 0);
        log.info("Encryption maintenance: {} row(s) of {} re-encrypted with master key version {}, {} error(s)", reencrypted, table.name(), currentVersion[0] & 0xFF, failedIds.size());
    }

    /** @return the number of rows updated; updated rows leave the select (their version byte is current now) */
    private int reencryptBatch(final Table table, final byte[] currentVersion, final Set<Long> failedIds) {
        final List<Object[]> updates = fetchOutdated(table, currentVersion).stream()
                .map(row -> tryReencrypt(row, table, failedIds))
                .filter(Objects::nonNull)
                .toList();
        if (!updates.isEmpty()) {
            jdbcTemplate.batchUpdate(table.updateStatement(), updates);
        }
        return updates.size();
    }

    private List<Row> fetchOutdated(final Table table, final byte[] currentVersion) {
        return jdbcTemplate.query(table.selectOutdated(), statement -> {
            statement.setMaxRows(Math.max(1, properties.maintenance().batchSize())); // rows per batch / transaction
            statement.setBytes(1, currentVersion);
        }, (rs, rowNum) -> Row.read(rs, table));
    }

    /** @return the update parameters, or null when the row cannot be processed (logged once per row) */
    private Object[] tryReencrypt(final Row row, final Table table, final Set<Long> failedIds) {
        try {
            return reencrypt(row, table);
        } catch (RuntimeException e) {
            if (failedIds.add(row.id())) {
                log.error("Encryption maintenance: cannot re-encrypt {} id {}", table.name(), row.id(), e);
            }
            return null;
        }
    }

    /** A fetched row: raw values only, so that reading never fails because of one bad row. */
    private record Row(long id, byte[] key, List<byte[]> encrypted) {
        static Row read(final ResultSet rs, final Table table) throws SQLException {
            final List<byte[]> encrypted = new ArrayList<>();
            for (int field = 0; field < table.fields().size(); field++) {
                encrypted.add(rs.getBytes(COLUMN_FIRST_ENCRYPTED + field));
            }
            return new Row(rs.getLong(COLUMN_ID), rs.getBytes(COLUMN_KEY), encrypted);
        }
    }

    /** Parameters for {@link Table#updateStatement()}: (encrypted, hash) per field, the new wrapped data key, the id. */
    private Object[] reencrypt(final Row row, final Table table) {
        final Object[] params = new Object[table.fields().size() * 2 + 2]; // for each field cipher and hash, plus key and id
        final Key oldKey = keyEnvelope.unwrap(row.key());
        final Key newKey = EncryptionUtils.generateKey(); // a new data key for each row
        int i = 0;
        for (final byte[] encrypted : row.encrypted()) {
            // no value (null): encrypted and hash stay null
            final String clearText = EncryptionUtils.decrypt(encrypted, oldKey);
            params[i++] = EncryptionUtils.encryptString(clearText, newKey);
            params[i++] = blindIndex.hash(clearText);
        }
        params[i++] = keyEnvelope.wrap(newKey); // the new key
        params[i] = row.id();
        return params;
    }
}
