package com.carepay.demo.library;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.carepay.demo.BaseIntegrationTests;
import com.carepay.demo.security.EncryptedString;
import com.carepay.demo.security.keys.BlindIndex;
import com.carepay.demo.security.keys.MasterKeyProvider;
import jakarta.persistence.EntityManager;
import javax.crypto.Mac;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Exact-match search on an encrypted alias through its stored hash.
 * <p>
 * The hash is SHA-256 of the <em>lower-cased</em> clear text, so the search is exact on content but
 * deliberately case-<em>in</em>sensitive. Every test uses a unique alias, as the database is shared and already
 * contains seeded data. Tests roll back.
 */
@Transactional
class BookAliasHashSearchIntegrationTest extends BaseIntegrationTests {

    @Autowired
    BookRepository bookRepository;
    @Autowired
    AuthorRepository authorRepository;
    @Autowired
    LibraryRepository libraryRepository;
    @Autowired
    EntityManager em;
    @Autowired
    BlindIndex blindIndex;
    @Autowired
    MasterKeyProvider masterKeyProvider;

    private static String uniqueAlias() {
        return "Alias" + UUID.randomUUID().toString().replace("-", "");
    }

    private Long saveBook(final String title, final String alias) {
        final var author = authorRepository.save(AuthorEntity.builder().firstName("f").lastName("l").user("u-" + UUID.randomUUID()).build());
        final var library = libraryRepository.save(LibraryEntity.builder().name("lib-" + UUID.randomUUID()).build());
        final var encrypted = alias == null ? null : EncryptedString.of(alias);
        final Long id = bookRepository.saveAndFlush(BookEntity.builder().title(title).alias(encrypted).author(author).library(library).build()).getId();
        em.clear();
        return id;
    }

    private List<Long> idsWithHash(final byte[] hash) {
        return em.createQuery("select b.id from BookEntity b where b.alias.hash = :hash", Long.class)
                .setParameter("hash", hash).getResultList();
    }

    /** Independent re-computation: HMAC-SHA256 under the blind-index key. */
    private byte[] hmac(final String s) throws Exception {
        final Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(masterKeyProvider.blindIndexKey());
        return mac.doFinal(s.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void exactAliasFindsTheBook() {
        final String alias = uniqueAlias();
        final Long id = saveBook("t", alias);

        assertThat(bookRepository.findByAliasHash(blindIndex.hash(alias))).hasValueSatisfying(b -> assertThat(b.getId()).isEqualTo(id));
    }

    @Test
    void searchHashIsHmacSha256OfLowerCasedAlias() throws Exception {
        final String alias = uniqueAlias();
        final Long id = saveBook("t", alias);

        assertThat(idsWithHash(hmac(alias.toLowerCase(Locale.ROOT)))).containsExactly(id);
    }

    @Test
    void searchIgnoresCaseOfTheSearchTerm() {
        final String alias = uniqueAlias(); // mixed case
        final Long id = saveBook("t", alias);

        for (final String probe : new String[]{alias, alias.toLowerCase(Locale.ROOT), alias.toUpperCase(Locale.ROOT), swapCase(alias)}) {
            assertThat(idsWithHash(blindIndex.hash(probe))).as(probe).containsExactly(id);
        }
    }

    @Test
    void searchIgnoresCaseOfTheStoredAlias() {
        final String alias = uniqueAlias();
        final Long id = saveBook("t", alias.toUpperCase(Locale.ROOT)); // stored upper case, searched lower case

        assertThat(idsWithHash(blindIndex.hash(alias.toLowerCase(Locale.ROOT)))).containsExactly(id);
    }

    @Test
    void aliasesDifferingOnlyInCaseShareAHashAndAreBothFound() {
        final String alias = uniqueAlias();
        final Long lower = saveBook("a", alias.toLowerCase(Locale.ROOT));
        final Long upper = saveBook("b", alias.toUpperCase(Locale.ROOT));

        assertThat(idsWithHash(blindIndex.hash(alias))).containsExactlyInAnyOrder(lower, upper);
    }

    @Test
    void nonAsciiAliasMatchesRegardlessOfCase() {
        final String alias = "Écolé-" + UUID.randomUUID();
        final Long id = saveBook("t", alias);

        assertThat(idsWithHash(blindIndex.hash(alias.toUpperCase(Locale.ROOT)))).containsExactly(id);
        assertThat(idsWithHash(blindIndex.hash(alias.toLowerCase(Locale.ROOT)))).containsExactly(id);
    }

    @Test
    void onlyExactContentMatches() {
        final String alias = uniqueAlias();
        saveBook("t", alias);

        for (final String probe : new String[]{
                alias.substring(1), alias.substring(0, alias.length() - 1), // partial
                alias + "x", "x" + alias,                                  // longer
                " " + alias, alias + " ",                                   // whitespace is significant
                alias.replace("Alias", "Alia s"), ""}) {
            assertThat(idsWithHash(blindIndex.hash(probe))).as("probe '%s'", probe).isEmpty();
        }
    }

    @Test
    void unknownAliasFindsNothing() {
        saveBook("t", uniqueAlias());

        assertThat(bookRepository.findByAliasHash(blindIndex.hash(uniqueAlias()))).isEmpty();
    }

    @Test
    void booksWithoutAliasAreNeverMatched() {
        final Long id = saveBook("t", null);

        assertThat(idsWithHash(blindIndex.hash(""))).doesNotContain(id);
        assertThat(idsWithHash(blindIndex.hash(uniqueAlias()))).doesNotContain(id);
    }

    @Test
    void searchFollowsAliasUpdates() {
        final String before = uniqueAlias();
        final String after = uniqueAlias();
        final Long id = saveBook("t", before);

        final BookEntity book = bookRepository.findById(id).orElseThrow();
        book.setAlias(EncryptedString.of(after));
        bookRepository.saveAndFlush(book);
        em.clear();

        assertThat(idsWithHash(blindIndex.hash(before))).isEmpty();
        assertThat(idsWithHash(blindIndex.hash(after))).containsExactly(id);
    }

    @Test
    void foundBookDecryptsToTheOriginalCasing() {
        final String alias = uniqueAlias();
        saveBook("t", alias);

        final BookEntity found = bookRepository.findByAliasHash(blindIndex.hash(alias.toUpperCase(Locale.ROOT))).orElseThrow();

        assertThat(found.getAlias().decrypt()).isEqualTo(alias); // hash is case-folded, ciphertext is not
    }

    private static String swapCase(final String s) {
        final StringBuilder sb = new StringBuilder();
        for (final char c : s.toCharArray()) {
            sb.append(Character.isUpperCase(c) ? Character.toLowerCase(c) : Character.toUpperCase(c));
        }
        return sb.toString();
    }
}
