package com.carepay.demo.library;

import java.util.ArrayList;
import java.util.Collection;

import com.carepay.demo.security.SpiceDBClient;
import com.carepay.demo.security.ZanzibarClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/** SpiceDB relationships written when an aggregate is created, plus the events/entity behaviour behind them. */
@ExtendWith(MockitoExtension.class)
class EventListenersTest {
    @Mock
    ZanzibarClient zanzibarClient;
    @Mock
    SpiceDBClient spiceDBClient;

    private static LibraryEntity library(final Long id, final String name, final String user, final LibraryEntity parent) {
        final var library = LibraryEntity.builder().name(name).user(user).parent(parent).build();
        ReflectionTestUtils.setField(library, "id", id);
        return library;
    }

    private static AuthorEntity author(final Long id, final String user) {
        return AuthorEntity.builder().id(id).user(user).build();
    }

    private static Collection<Object> domainEvents(final Object aggregate) {
        return ReflectionTestUtils.invokeMethod(aggregate, "domainEvents");
    }

    // region listeners
    @Test
    void bookCreatedWritesAuthorAndLibraryRelations() {
        final var book = BookEntity.builder().id(10L).author(author(2L, "u")).library(library(4L, "l", null, null)).build();

        new BookEventListener(zanzibarClient).onBookCreatedEvent(new BookCreatedEvent(book));

        verify(zanzibarClient).addRelation("book", 10L, "author", "author", 2L);
        verify(zanzibarClient).addRelation("book", 10L, "library", "library", 4L);
        verifyNoMoreInteractions(zanzibarClient);
    }

    @Test
    void bookWithoutLibraryOnlyWritesAuthorRelation() {
        final var book = BookEntity.builder().id(10L).author(author(2L, "u")).build();

        new BookEventListener(zanzibarClient).onBookCreatedEvent(new BookCreatedEvent(book));

        verify(zanzibarClient).addRelation("book", 10L, "author", "author", 2L);
        verifyNoMoreInteractions(zanzibarClient);
    }

    @Test
    void authorCreatedWritesUserRelation() {
        new AuthorEventListener(zanzibarClient).onAuthorCreatedEvent(new AuthorCreatedEvent(author(2L, "tolkien")));

        verify(zanzibarClient).addRelation("author", 2L, "user", "user", "tolkien");
        verifyNoMoreInteractions(zanzibarClient);
    }

    @Test
    void libraryWithParentAndUserWritesParentAndAdminRelations() {
        final var parent = library(1L, "parent", null, null);

        new LibraryEventListener(spiceDBClient).onLibraryCreatedEvent(new LibraryCreatedEvent(library(5L, "child", "boss", parent)));

        verify(spiceDBClient).addRelation("library", 5L, "parent", "library", 1L);
        verify(spiceDBClient).addRelation("library", 5L, "admin", "user", "boss");
        verifyNoMoreInteractions(spiceDBClient);
    }

    @Test
    void libraryWithoutParentOnlyWritesAdminRelation() {
        new LibraryEventListener(spiceDBClient).onLibraryCreatedEvent(new LibraryCreatedEvent(library(5L, "root", "boss", null)));

        verify(spiceDBClient).addRelation("library", 5L, "admin", "user", "boss");
        verifyNoMoreInteractions(spiceDBClient);
    }

    @Test
    void libraryWithoutUserOnlyWritesParentRelation() {
        new LibraryEventListener(spiceDBClient).onLibraryCreatedEvent(new LibraryCreatedEvent(library(5L, "child", null, library(1L, "p", null, null))));

        verify(spiceDBClient).addRelation("library", 5L, "parent", "library", 1L);
        verifyNoMoreInteractions(spiceDBClient);
    }

    @Test
    void libraryWithoutParentAndUserWritesNothing() {
        new LibraryEventListener(spiceDBClient).onLibraryCreatedEvent(new LibraryCreatedEvent(library(5L, "lonely", null, null)));

        verifyNoMoreInteractions(spiceDBClient);
    }
    // endregion

    // region events
    @Test
    void libraryCreatedEventExposesParentAndUser() {
        final var withParent = new LibraryCreatedEvent(library(5L, "c", "u", library(1L, "p", null, null)));
        final var without = new LibraryCreatedEvent(library(6L, "r", null, null));

        assertThat(withParent.hasParent()).isTrue();
        assertThat(withParent.getParentId()).isEqualTo(1L);
        assertThat(withParent.getLibraryId()).isEqualTo(5L);
        assertThat(withParent.getUser()).isEqualTo("u");
        assertThat(without.hasParent()).isFalse();
        assertThat(without.getParentId()).isNull();
    }

    @Test
    void bookAndAuthorCreatedEventsExposeIds() {
        final var book = BookEntity.builder().id(10L).author(author(2L, "u")).library(library(4L, "l", null, null)).build();

        final var bookEvent = new BookCreatedEvent(book);
        assertThat(bookEvent.getBookId()).isEqualTo(10L);
        assertThat(bookEvent.getAuthorId()).isEqualTo(2L);
        assertThat(bookEvent.getLibraryId()).isEqualTo(4L);
        final var authorEvent = new AuthorCreatedEvent(author(2L, "u"));
        assertThat(authorEvent.getAuthorId()).isEqualTo(2L);
        assertThat(authorEvent.getUsername()).isEqualTo("u");
    }
    // endregion

    // region entities
    @Test
    void persistingAnAggregateRegistersItsCreatedEvent() {
        final var book = BookEntity.builder().build();
        book.onBookCreated();
        final var author = author(1L, "u");
        author.onCreate();
        final var library = library(1L, "n", null, null);
        library.onCreate();

        assertThat(domainEvents(book)).singleElement().isEqualTo(new BookCreatedEvent(book));
        assertThat(domainEvents(author)).singleElement().isEqualTo(new AuthorCreatedEvent(author));
        assertThat(domainEvents(library)).singleElement().isEqualTo(new LibraryCreatedEvent(library));
    }

    @Test
    void addBookLinksBothSides() {
        final var author = AuthorEntity.builder().id(1L).books(new ArrayList<>()).build();
        final var book = BookEntity.builder().build();

        author.addBook(book);

        assertThat(book.getAuthor()).isSameAs(author);
        assertThat(author.getBooks()).containsExactly(book);
    }
    // endregion
}
