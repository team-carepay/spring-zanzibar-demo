package com.carepay.demo.library;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import com.carepay.demo.BaseIntegrationTests;
import com.carepay.demo.security.CipherTextString;
import com.carepay.demo.security.EncryptedString;
import com.carepay.demo.security.keys.BlindIndex;
import com.carepay.demo.security.keys.MasterKeyProvider;
import com.carepay.demo.security.keys.KeyEnvelope;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * End-to-end tests for transparent {@link EncryptedString} field encryption, using {@code BookEntity.alias}.
 * <p>
 * Each test runs in a transaction that is rolled back, so no data is left behind (and no
 * after-commit events are published to Kafka/SpiceDB). Raw column values are inspected through
 * {@link JdbcTemplate} on the same connection, to prove what is really stored.
 */
@Transactional
class BookAliasEncryptionIntegrationTest extends BaseIntegrationTests {

    @Autowired
    BookRepository bookRepository;
    @Autowired
    AuthorRepository authorRepository;
    @Autowired
    LibraryRepository libraryRepository;
    @Autowired
    EntityManager em;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    BlindIndex blindIndex;
    @Autowired
    KeyEnvelope keyEnvelope;
    @Autowired
    MasterKeyProvider masterKeyProvider;

    // region helpers
    private BookEntity saveBook(final String title, final EncryptedString alias) {
        // BookCreatedEvent (published on persist) requires an author and a library
        final var author = authorRepository.save(AuthorEntity.builder().firstName("f").lastName("l").user("u-" + UUID.randomUUID()).build());
        final var library = libraryRepository.save(LibraryEntity.builder().name("lib-" + UUID.randomUUID()).build());
        final BookEntity book = bookRepository.saveAndFlush(BookEntity.builder().title(title).alias(alias).author(author).library(library).build());
        em.clear(); // force the next read to go through PRE_LOAD
        return book;
    }

    private BookEntity reload(final Long id) {
        em.clear();
        return bookRepository.findById(id).orElseThrow();
    }

    private Map<String, Object> row(final Long id) {
        return jdbc.queryForMap("select encryption_key, alias_encrypted, alias_hash from book_entity where id = ?", id);
    }
    // endregion

    // region insert
    @Test
    void insertStoresCiphertextNotPlaintext() {
        final Long id = saveBook("t", EncryptedString.of("Tolkien")).getId();

        final byte[] stored = (byte[]) row(id).get("alias_encrypted");
        assertThat(stored).isNotEmpty();
        assertThat(new String(stored, StandardCharsets.ISO_8859_1)).doesNotContain("Tolkien");
        assertThat(stored).isNotEqualTo("Tolkien".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void insertStoresLowercaseSha256HashOfAlias() {
        final Long id = saveBook("t", EncryptedString.of("Tolkien")).getId();

        assertThat((byte[]) row(id).get("alias_hash")).isEqualTo(blindIndex.hash("tolkien"));
    }

    @Test
    void insertStoresDataKeyWrappedInCompact41ByteEnvelope() {
        final Long id = saveBook("t", EncryptedString.of("Tolkien")).getId();

        final byte[] stored = (byte[]) row(id).get("encryption_key");
        assertThat(stored).hasSize(41); // 1 byte master key version + 40 bytes AES-KWP of the 32 byte key
        assertThat(keyEnvelope.versionOf(stored)).isEqualTo(masterKeyProvider.currentVersion());
        assertThat(keyEnvelope.unwrap(stored).getEncoded()).hasSize(32); // AES-256
    }

    @Test
    void sameAliasInDifferentBooksGetsDifferentKeysAndCiphertextButSameHash() {
        final Long a = saveBook("a", EncryptedString.of("same")).getId();
        final Long b = saveBook("b", EncryptedString.of("same")).getId();

        assertThat(row(a).get("encryption_key")).isNotEqualTo(row(b).get("encryption_key"));
        assertThat(row(a).get("alias_encrypted")).isNotEqualTo(row(b).get("alias_encrypted"));
        assertThat(row(a).get("alias_hash")).isEqualTo(row(b).get("alias_hash"));
    }

    @Test
    void nullAliasStaysNull() {
        final Long id = saveBook("t", null).getId();

        assertThat(row(id).get("alias_encrypted")).isNull();
        assertThat(row(id).get("alias_hash")).isNull();
        assertThat(reload(id).getAlias()).isNull();
    }
    // endregion

    // region load / decrypt
    @Test
    void loadedAliasIsCipherTextThatDecryptsToOriginal() {
        final Long id = saveBook("t", EncryptedString.of("Tolkien")).getId();

        final EncryptedString alias = reload(id).getAlias();

        assertThat(alias).isInstanceOf(CipherTextString.class);
        assertThat(alias.decrypt()).isEqualTo("Tolkien");
    }

    @Test
    void loadedKeyMatchesStoredKey() {
        final Long id = saveBook("t", EncryptedString.of("Tolkien")).getId();

        final Key key = reload(id).getEncryptionKey();

        assertThat(key.getAlgorithm()).isEqualTo("AES");
        assertThat(key.getEncoded()).isEqualTo(keyEnvelope.unwrap((byte[]) row(id).get("encryption_key")).getEncoded());
    }

    @Test
    void roundTripPreservesCaseUnicodeAndWhitespace() {
        for (final String value : new String[]{"MiXeD Case", "  padded  ", "ünïcödé ✓ 日本語 🚀", "a"}) {
            final Long id = saveBook("t", EncryptedString.of(value)).getId();
            assertThat(reload(id).getAlias().decrypt()).as("alias '%s'", value).isEqualTo(value);
        }
    }

    @Test
    void emptyAliasIsStoredWithoutCiphertextAndReadsBackAsNull() {
        final Long id = saveBook("t", EncryptedString.of("")).getId();

        assertThat(row(id).get("alias_encrypted")).isNull(); // nothing to encrypt
        assertThat((byte[]) row(id).get("alias_hash")).isEqualTo(blindIndex.hash(""));
        assertThat(reload(id).getAlias().decrypt()).isNull();
    }

    @Test
    void longestAliasThatFitsColumnRoundTrips() {
        // AES-GCM adds a 16-byte tag (and possibly a 12-byte IV)
        final String value = "x".repeat(200);
        final Long id = saveBook("t", EncryptedString.of(value)).getId();

        assertThat(reload(id).getAlias().decrypt()).isEqualTo(value);
    }

    @Test
    void tamperedCiphertextIsRejectedOnDecrypt() {
        final Long id = saveBook("t", EncryptedString.of("Tolkien")).getId();
        final byte[] tampered = ((byte[]) row(id).get("alias_encrypted")).clone();
        tampered[0] ^= 0x01;
        jdbc.update("update book_entity set alias_encrypted = ? where id = ?", tampered, id);

        final EncryptedString alias = reload(id).getAlias();

        assertThatThrownBy(alias::decrypt).isInstanceOf(Exception.class); // GCM authentication failure
    }

    @Test
    void ciphertextCannotBeDecryptedWithAnotherRowsKey() {
        final Long a = saveBook("a", EncryptedString.of("secret")).getId();
        final Long b = saveBook("b", EncryptedString.of("other")).getId();
        final EncryptedString aliasA = reload(a).getAlias();
        final Key keyB = reload(b).getEncryptionKey();

        final CipherTextString wrongKey = new CipherTextString(aliasA, keyB);

        assertThatThrownBy(wrongKey::decrypt).isInstanceOf(Exception.class);
    }
    // endregion

    // region update
    @Test
    void updatingOtherFieldKeepsCiphertextHashAndKey() {
        final Long id = saveBook("old", EncryptedString.of("Tolkien")).getId();
        final Map<String, Object> before = row(id);

        final BookEntity book = reload(id);
        book.setTitle("new");
        bookRepository.saveAndFlush(book);

        final Map<String, Object> after = row(id);
        for (final String column : before.keySet()) {
            assertThat((byte[]) after.get(column)).as(column).isEqualTo((byte[]) before.get(column));
        }
        assertThat(reload(id).getAlias().decrypt()).isEqualTo("Tolkien");
    }

    @Test
    void updatingAliasReEncryptsWithSameKey() {
        final Long id = saveBook("t", EncryptedString.of("Tolkien")).getId();
        final Map<String, Object> before = row(id);

        final BookEntity book = reload(id);
        book.setAlias(EncryptedString.of("Lewis"));
        bookRepository.saveAndFlush(book);

        final Map<String, Object> after = row(id);
        assertThat(after.get("encryption_key")).isEqualTo(before.get("encryption_key"));
        assertThat(after.get("alias_encrypted")).isNotEqualTo(before.get("alias_encrypted"));
        assertThat((byte[]) after.get("alias_hash")).isEqualTo(blindIndex.hash("lewis"));
        assertThat(reload(id).getAlias().decrypt()).isEqualTo("Lewis");
    }

    @Test
    void settingAliasToNullClearsColumns() {
        final Long id = saveBook("t", EncryptedString.of("Tolkien")).getId();

        final BookEntity book = reload(id);
        book.setAlias(null);
        bookRepository.saveAndFlush(book);

        assertThat(row(id).get("alias_encrypted")).isNull();
        assertThat(row(id).get("alias_hash")).isNull();
        assertThat(reload(id).getAlias()).isNull();
    }

    /** Regression: a ClearTextString used to look like a null embeddable to Hibernate and was never written. */
    @Test
    void aliasAddedLaterToBookWithoutAliasIsEncrypted() {
        final Long id = saveBook("t", null).getId();

        final BookEntity book = reload(id);
        book.setAlias(EncryptedString.of("Late"));
        bookRepository.saveAndFlush(book);

        assertThat((byte[]) row(id).get("encryption_key")).hasSize(41);
        assertThat(reload(id).getAlias().decrypt()).isEqualTo("Late");
    }
    // endregion

    // region search by hash
    @Test
    void findByAliasHashIsCaseInsensitive() {
        final String alias = "Alias" + UUID.randomUUID(); // unique: the seeded database already contains 'Tolkien'
        final Long id = saveBook("t", EncryptedString.of(alias)).getId();
        em.clear();

        for (final String probe : new String[]{alias, alias.toLowerCase(Locale.ROOT), alias.toUpperCase(Locale.ROOT)}) {
            assertThat(bookRepository.findByAliasHash(blindIndex.hash(probe)))
                    .as(probe).hasValueSatisfying(b -> assertThat(b.getId()).isEqualTo(id));
        }
    }

    @Test
    void findByAliasHashFindsNothingForUnknownAlias() {
        saveBook("t", EncryptedString.of("Tolkien"));

        assertThat(bookRepository.findByAliasHash(blindIndex.hash("nobody"))).isEmpty();
    }

    @Test
    void entityFoundByHashHasDecryptableAlias() {
        final String alias = "Alias" + UUID.randomUUID();
        saveBook("t", EncryptedString.of(alias));
        em.clear();

        final BookEntity found = bookRepository.findByAliasHash(blindIndex.hash(alias)).orElseThrow();

        assertThat(found.getAlias().decrypt()).isEqualTo(alias);
    }
    // endregion

    @Test
    void storedBytesAreNotTheClearTextBytes() {
        final Long id = saveBook("t", EncryptedString.of("Tolkien")).getId();

        assertThat(Arrays.equals((byte[]) row(id).get("alias_hash"), "Tolkien".getBytes(StandardCharsets.UTF_8))).isFalse();
    }
}
