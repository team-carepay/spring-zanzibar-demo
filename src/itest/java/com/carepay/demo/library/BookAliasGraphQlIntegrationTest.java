package com.carepay.demo.library;

import java.nio.charset.StandardCharsets;
import java.util.Set;

import com.carepay.demo.security.EncryptedString;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The encrypted alias is never part of a book; the bookAlias query and GET /books/{id}/alias decrypt it, for users who may view the book. */
class BookAliasGraphQlIntegrationTest extends ApiIntegrationTestSupport {

    @Autowired
    EntityManager entityManager;
    @Autowired
    JdbcTemplate jdbc;

    /** Saves a book, makes it the only one listed by authorbooks, and clears the session so that it is really loaded. */
    private Long listedBook(final String alias) {
        final BookEntity book = newBook(newAuthor(), newLibrary());
        if (alias != null) {
            book.setAlias(EncryptedString.of(alias));
        }
        entityManager.flush();
        entityManager.clear();
        doReturn(Set.of(book.getId().toString())).when(spiceDb).getAllowedResources(anyString(), anyString());
        return book.getId();
    }

    private GraphQlTester.Response bookAlias(final Long id) {
        return graphQlTester.document("{ bookAlias(bookId: " + id + ") }").execute();
    }

    @Test
    @WithMockUser(authorities = "author")
    void bookAliasIsDecryptedWhenTheUserMayViewTheBook() {
        final Long id = listedBook("Tollers");
        spiceDbGrants(true);

        bookAlias(id).path("bookAlias").entity(String.class).isEqualTo("Tollers");
    }

    @Test
    @WithMockUser(authorities = "author")
    void bookAliasIsRefusedWhenTheUserMayNotViewTheBook() {
        final Long id = listedBook("Tollers");
        spiceDbGrants(false);

        bookAlias(id).errors().satisfy(errors -> assertThat(errors).hasSize(1))
                .path("bookAlias").valueIsNull();
    }

    @Test
    @WithMockUser(authorities = "admin")
    void bookWithoutAliasIsNull() {
        bookAlias(listedBook(null)).errors().verify().path("bookAlias").valueIsNull();
    }

    @Test
    @WithMockUser(authorities = "admin")
    void unknownBookIsAnError() {
        bookAlias(Long.MAX_VALUE).errors().satisfy(errors -> assertThat(errors).hasSize(1));
    }

    @Test
    @WithMockUser(authorities = "author")
    void bookTypeHasNoAliasField() {
        listedBook("Tollers");

        graphQlTester.document("{ authorbooks { edges { node { title alias } } } }").execute()
                .errors().satisfy(errors -> assertThat(errors).singleElement()
                        .satisfies(error -> assertThat(error.getMessage()).contains("alias")));
    }

    @Test
    @WithMockUser(authorities = "author")
    void listingBooksNeverDecrypts() {
        final Long id = listedBook("Tollers");
        jdbc.update("update book_entity set alias_encrypted = ? where id = ?", new byte[40], id); // decrypting this would fail
        spiceDbGrants(true);

        graphQlTester.document("{ authorbooks { edges { node { title } } } }").execute()
                .path("authorbooks.edges[0].node.title").hasValue(); // fails on any error
        bookAlias(id).errors().satisfy(errors -> assertThat(errors).hasSize(1));
    }

    @Test
    @WithMockUser(authorities = "author")
    void restDecryptsTheAliasWhenTheUserMayViewTheBook() throws Exception {
        final Long id = listedBook("Tollers");

        spiceDbGrants(true);
        mockMvc.perform(get("/books/{id}/alias", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.alias").value("Tollers"));

        spiceDbGrants(false);
        mockMvc.perform(get("/books/{id}/alias", id)).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "admin")
    void restAliasOfUnknownBookIsNotFoundAndOfBookWithoutAliasIsNull() throws Exception {
        mockMvc.perform(get("/books/{id}/alias", Long.MAX_VALUE)).andExpect(status().isNotFound());
        mockMvc.perform(get("/books/{id}/alias", listedBook(null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.alias").doesNotExist()); // null (empty values are left out of the JSON)
    }

    @Test
    void restAliasRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/books/{id}/alias", 1)).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(authorities = "admin")
    void aliasIsNotPartOfTheRestList() throws Exception {
        listedBook("Tollers");

        mockMvc.perform(get("/books")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title").exists())
                .andExpect(jsonPath("$.content[0].alias").doesNotExist());
    }

    @Test
    @WithMockUser(authorities = "admin")
    void singleBookOverRestDoesNotExposeTheEntity() throws Exception {
        final Long id = listedBook("Tollers");

        mockMvc.perform(get("/books/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.authorId").isNumber())
                .andExpect(jsonPath("$.author").doesNotExist())
                .andExpect(jsonPath("$.alias").doesNotExist());
    }

    @Test
    @WithMockUser(authorities = "admin")
    void createBookStoresTheAliasEncrypted() {
        final Long id = graphQlTester.document("""
                        mutation($authorId: ID!) { createBook(createBookRequest: {title: "t", authorId: $authorId, alias: "Tollers"}) { id } }""")
                .variable("authorId", newAuthor().getId()).execute()
                .path("createBook.id").entity(Long.class).get();

        assertThat(storedAlias(id)).isEqualTo("Tollers");
        assertThat(new String(jdbc.queryForObject("select alias_encrypted from book_entity where id = ?", byte[].class, id), StandardCharsets.ISO_8859_1))
                .doesNotContain("Tollers");
        // the created event holds the entity, and goes to the event_publication table and Kafka
        assertThat(jdbc.queryForList("select serialized_event from event_publication where serialized_event like ?", String.class, "%\"bookId\":" + id + "%"))
                .isNotEmpty().allSatisfy(event -> assertThat(event).doesNotContain("Tollers", "alias"));
    }

    @Test
    @WithMockUser(authorities = "admin")
    void updateBookChangesKeepsOrClearsTheAlias() {
        final Long id = listedBook("Tollers");

        update(id, ", alias: \"Ronald\"");
        assertThat(storedAlias(id)).isEqualTo("Ronald");

        update(id, ""); // omitted: unchanged
        assertThat(storedAlias(id)).isEqualTo("Ronald");

        update(id, ", alias: \"\""); // empty: clears it
        assertThat(storedAlias(id)).isNull();
        assertThat(jdbc.queryForMap("select alias_encrypted, alias_hash from book_entity where id = ?", id).values()).containsOnlyNulls();

        update(id, ", alias: \"Again\""); // and can be set when there was none
        assertThat(storedAlias(id)).isEqualTo("Again");
    }

    private void update(final Long id, final String alias) {
        graphQlTester.document("mutation { updateBook(updateBookRequest: {id: " + id + ", title: \"t\"" + alias + "}) { id } }").executeAndVerify();
        entityManager.flush();
        entityManager.clear();
    }

    private String storedAlias(final Long id) {
        entityManager.flush();
        entityManager.clear();
        final EncryptedString alias = bookRepository.findById(id).orElseThrow().getAlias();
        return alias != null ? alias.decrypt() : null;
    }
}
