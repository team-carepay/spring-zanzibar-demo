package com.carepay.demo.security;

import java.security.Key;
import java.util.Map;
import java.util.UUID;
import javax.crypto.Cipher;

import com.carepay.demo.BaseIntegrationTests;
import com.carepay.demo.security.keys.BlindIndex;
import com.carepay.demo.security.keys.EncryptionMaintenance;
import com.carepay.demo.security.keys.KeyEnvelope;
import com.carepay.demo.security.keys.MasterKeyProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Master key rotation job against the real database. application-itest.yml adds master key version 1 but pins version 0
 * as the current one (like a rollback of a key rotation), so rows wrapped with version 1 are "old". Everything committed
 * by the shared context stays on version 0, readable by bootRun. Rows are inserted raw inside a rolled-back transaction;
 * the job joins that transaction.
 */
@ExtendWith(OutputCaptureExtension.class)
@Transactional
class EncryptionMaintenanceIntegrationTest extends BaseIntegrationTests {
    // application-itest.yml: master key versions 0 and 1, 0 pinned as current (what bootRun uses too), batch size 2
    private static final int OLD = 1;
    private static final int CURRENT = 0;

    @Autowired
    EncryptionMaintenance maintenance;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    KeyEnvelope keyEnvelope;
    @Autowired
    BlindIndex blindIndex;
    @Autowired
    MasterKeyProvider masterKeyProvider;

    /** Wraps like a previous run of the application would have: with a specific master key version. */
    private byte[] wrapWith(final int version, final Key dataKey) throws Exception {
        final Cipher cipher = Cipher.getInstance("AESWrapPad");
        cipher.init(Cipher.WRAP_MODE, masterKeyProvider.masterKey(version));
        final byte[] wrapped = cipher.wrap(dataKey);
        final byte[] envelope = new byte[1 + wrapped.length];
        envelope[0] = (byte) version;
        System.arraycopy(wrapped, 0, envelope, 1, wrapped.length);
        return envelope;
    }

    /** Row written under the old master key: its own data key, ciphertext and a (stale) hash. */
    private Long insertOldBook(final String alias) throws Exception {
        final var dataKey = EncryptionUtils.generateKey();
        return insertBook(wrapWith(OLD, dataKey), EncryptionUtils.encryptString(alias, dataKey), new byte[32]);
    }

    private Long insertBook(final byte[] key, final byte[] encrypted, final byte[] hash) {
        final String title = "maint-" + UUID.randomUUID();
        jdbc.update("insert into book_entity (title, encryption_key, alias_encrypted, alias_hash) values (?,?,?,?)", title, key, encrypted, hash);
        return jdbc.queryForObject("select id from book_entity where title = ?", Long.class, title);
    }

    private Map<String, Object> row(final Long id) {
        return jdbc.queryForMap("select encryption_key, alias_encrypted, alias_hash from book_entity where id = ?", id);
    }

    private String decryptedAlias(final Long id) {
        final Map<String, Object> row = row(id);
        return EncryptionUtils.decrypt((byte[]) row.get("alias_encrypted"), keyEnvelope.unwrap((byte[]) row.get("encryption_key")));
    }

    @Test
    void highestMasterKeyVersionIsTheCurrentOne() {
        assertThat(masterKeyProvider.currentVersion()).isEqualTo(CURRENT);
    }

    @Test
    void oldRowGetsNewDataKeyIsReEncryptedAndReindexed() throws Exception {
        final String alias = "Old" + UUID.randomUUID();
        final Long id = insertOldBook(alias);
        final Map<String, Object> before = row(id);
        final Key oldDataKey = keyEnvelope.unwrap((byte[]) before.get("encryption_key"));

        maintenance.run();

        final Map<String, Object> after = row(id);
        assertThat((byte[]) after.get("encryption_key")).hasSize(41);
        assertThat(keyEnvelope.versionOf((byte[]) after.get("encryption_key"))).isEqualTo(CURRENT);
        assertThat(keyEnvelope.unwrap((byte[]) after.get("encryption_key")).getEncoded()).isNotEqualTo(oldDataKey.getEncoded()); // new data key
        assertThat((byte[]) after.get("alias_encrypted")).isNotEqualTo((byte[]) before.get("alias_encrypted")); // re-encrypted
        assertThat((byte[]) after.get("alias_hash")).isEqualTo(blindIndex.hash(alias));
        assertThat(decryptedAlias(id)).isEqualTo(alias);
    }

    @Test
    void rowsOnTheCurrentVersionAreNotTouched() throws Exception {
        final var dataKey = EncryptionUtils.generateKey();
        final byte[] stale = new byte[32];
        final Long id = insertBook(wrapWith(CURRENT, dataKey), EncryptionUtils.encryptString("Current", dataKey), stale);
        final Map<String, Object> before = row(id);

        maintenance.run();

        assertThat((byte[]) row(id).get("encryption_key")).isEqualTo((byte[]) before.get("encryption_key"));
        assertThat((byte[]) row(id).get("alias_encrypted")).isEqualTo((byte[]) before.get("alias_encrypted"));
        assertThat((byte[]) row(id).get("alias_hash")).isEqualTo(stale);
    }

    @Test
    void secondRunHasNothingLeftToDo() throws Exception {
        final Long id = insertOldBook("Idem" + UUID.randomUUID());
        maintenance.run();
        final Map<String, Object> afterFirst = row(id);

        maintenance.run();

        assertThat((byte[]) row(id).get("encryption_key")).isEqualTo((byte[]) afterFirst.get("encryption_key"));
        assertThat((byte[]) row(id).get("alias_encrypted")).isEqualTo((byte[]) afterFirst.get("alias_encrypted"));
    }

    @Test
    void processesMoreRowsThanFitInOneBatchAndThenStops() throws Exception {
        final var ids = new java.util.ArrayList<Long>();
        final var aliases = new java.util.ArrayList<String>();
        for (int i = 0; i < 5; i++) { // batch size is 2
            aliases.add("Batch" + i + UUID.randomUUID());
            ids.add(insertOldBook(aliases.get(i)));
        }

        maintenance.run();

        for (int i = 0; i < ids.size(); i++) {
            assertThat(keyEnvelope.versionOf((byte[]) row(ids.get(i)).get("encryption_key"))).isEqualTo(CURRENT);
            assertThat(decryptedAlias(ids.get(i))).isEqualTo(aliases.get(i));
        }
        assertThat(jdbc.queryForObject("select count(*) from book_entity where substr(encryption_key, 1, 1) <> ?", Long.class, new byte[]{CURRENT})).isZero();
    }

    @Test
    void rowWithoutAliasKeepsNullsButGetsANewKey() throws Exception {
        final Key oldDataKey = EncryptionUtils.generateKey();
        final Long id = insertBook(wrapWith(OLD, oldDataKey), null, null);

        maintenance.run();

        final Map<String, Object> after = row(id);
        assertThat(keyEnvelope.versionOf((byte[]) after.get("encryption_key"))).isEqualTo(CURRENT);
        assertThat(keyEnvelope.unwrap((byte[]) after.get("encryption_key")).getEncoded()).isNotEqualTo(oldDataKey.getEncoded());
        assertThat(after.get("alias_encrypted")).isNull();
        assertThat(after.get("alias_hash")).isNull();
    }

    @Test
    void nullEncryptedValueAlsoNullsAStaleHash() throws Exception {
        final Long id = insertBook(wrapWith(OLD, EncryptionUtils.generateKey()), null, new byte[32]);

        maintenance.run();

        assertThat(row(id).get("alias_encrypted")).isNull();
        assertThat(row(id).get("alias_hash")).isNull();
    }

    private static byte[] unknownMasterKeyVersion() {
        final byte[] key = new byte[41];
        key[0] = (byte) 200; // no master key 200: e.g. retired too early
        return key;
    }

    @Test
    void unreadableRowIsLoggedAndTheRunContinuesWithTheOthers(final CapturedOutput output) throws Exception {
        final Long bad = insertBook(unknownMasterKeyVersion(), new byte[]{1}, new byte[]{1});
        final String alias = "Good" + UUID.randomUUID();
        final Long good = insertOldBook(alias);

        maintenance.run(); // does not throw

        assertThat(output).contains("cannot re-encrypt book_entity id " + bad).contains("version 200");
        assertThat(output).contains("1 error(s)"); // logged and counted once, although the row is fetched again by the next batch
        assertThat(output.getAll().split("cannot re-encrypt book_entity id " + bad + "\\R", -1)).hasSize(2);
        assertThat((byte[]) row(bad).get("encryption_key")).isEqualTo(unknownMasterKeyVersion()); // left as it was
        assertThat(keyEnvelope.versionOf((byte[]) row(good).get("encryption_key"))).isEqualTo(CURRENT);
        assertThat(decryptedAlias(good)).isEqualTo(alias);
    }

    @Test
    void stopsAfterABatchInWhichEveryRowFailed(final CapturedOutput output) throws Exception {
        final Long good = insertOldBook("Good" + UUID.randomUUID());
        final Long bad1 = insertBook(unknownMasterKeyVersion(), null, null);
        final Long bad2 = insertBook(unknownMasterKeyVersion(), null, null);
        final Long bad3 = insertBook(unknownMasterKeyVersion(), null, null);

        maintenance.run(); // must terminate although the bad rows never leave the select

        assertThat(keyEnvelope.versionOf((byte[]) row(good).get("encryption_key"))).isEqualTo(CURRENT);
        assertThat(output).contains("id " + bad1).contains("id " + bad2).contains("2 error(s)"); // batch size 2: bad3 was never attempted
        assertThat(output).doesNotContain("id " + bad3);
    }
}
