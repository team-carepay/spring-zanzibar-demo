package com.carepay.demo.library;

import java.util.UUID;

import com.carepay.demo.BaseIntegrationTests;
import tools.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.graphql.test.tester.GraphQlTester;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.http.MediaType;
import org.springframework.transaction.annotation.Transactional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;

/**
 * Shared setup for REST (MockMvc) and GraphQL (in-process) API tests.
 * <p>
 * Tests run inside a transaction that is rolled back, so nothing is committed: no leftover data in the shared
 * database, and no after-commit events towards Kafka or SpiceDB. SpiceDB is spied (BaseIntegrationTests) so that
 * fine-grained permission outcomes are deterministic; the role-based (Keycloak realm role) checks are exercised for real.
 */
@Transactional
abstract class ApiIntegrationTestSupport extends BaseIntegrationTests {

    @Autowired
    MockMvc mockMvc;
    @Autowired
    GraphQlTester graphQlTester;
    @Autowired
    ObjectMapper objectMapper;

    @Autowired
    AuthorRepository authorRepository;
    @Autowired
    LibraryRepository libraryRepository;
    @Autowired
    BookRepository bookRepository;

    /** Make every fine-grained permission check answer {@code granted}. */
    void spiceDbGrants(final boolean granted) {
        doReturn(granted).when(spiceDb).checkPermission(any(org.springframework.security.core.Authentication.class), anyString(), any(), anyString());
    }

    static String unique(final String prefix) {
        return prefix + "-" + UUID.randomUUID();
    }

    LibraryEntity newLibrary() {
        return libraryRepository.saveAndFlush(LibraryEntity.builder().name(unique("lib")).build());
    }

    AuthorEntity newAuthor() {
        return authorRepository.saveAndFlush(AuthorEntity.builder().firstName("first").lastName("last").user(unique("user")).build());
    }

    BookEntity newBook(final AuthorEntity author, final LibraryEntity library) {
        return bookRepository.saveAndFlush(BookEntity.builder().title(unique("title")).author(author).library(library).build());
    }

    MockHttpServletRequestBuilder json(final MockHttpServletRequestBuilder request, final Object body) throws Exception {
        return request.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }
}
