package com.carepay.demo.library;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.security.test.context.support.WithMockUser;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class LibraryApiIntegrationTest extends ApiIntegrationTestSupport {

    // region REST
    @Test
    @WithMockUser(authorities = "admin")
    void adminCreatesLibrary() throws Exception {
        final String name = unique("lib");

        mockMvc.perform(json(post("/libraries"), new CreateLibraryRequest(name, "boss", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(name))
                .andExpect(jsonPath("$.user").value("boss"))
                .andExpect(jsonPath("$.id").isNumber());

        assertThat(libraryRepository.findByName(name)).hasValueSatisfying(l -> assertThat(l.getUser()).isEqualTo("boss"));
    }

    @Test
    @WithMockUser(authorities = "admin")
    void libraryCanBeCreatedUnderAParent() throws Exception {
        final LibraryEntity parent = newLibrary();
        final String name = unique("child");

        mockMvc.perform(json(post("/libraries"), new CreateLibraryRequest(name, null, parent.getId()))).andExpect(status().isOk());

        assertThat(libraryRepository.findByName(name)).hasValueSatisfying(l -> assertThat(l.getParent().getId()).isEqualTo(parent.getId()));
    }

    @Test
    @WithMockUser(authorities = "member")
    void memberCannotCreateLibrary() throws Exception {
        mockMvc.perform(json(post("/libraries"), new CreateLibraryRequest(unique("lib"), null, null))).andExpect(status().isForbidden());
    }

    @Test
    void anonymousIsUnauthorized() throws Exception {
        mockMvc.perform(get("/libraries")).andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(authorities = {"member"})
    void memberListsLibraries() throws Exception {
        final LibraryEntity library = newLibrary();

        mockMvc.perform(get("/libraries").param("size", "1000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[*].name").value(hasItem(library.getName())));
    }

    @Test
    @WithMockUser(authorities = "stranger")
    void userWithoutKnownRoleCannotListLibraries() throws Exception {
        mockMvc.perform(get("/libraries")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "member")
    void getLibraryRequiresViewPermission() throws Exception {
        final LibraryEntity library = newLibrary();

        spiceDbGrants(true);
        mockMvc.perform(get("/libraries/{id}", library.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(library.getName()));

        spiceDbGrants(false);
        mockMvc.perform(get("/libraries/{id}", library.getId())).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "member")
    void getUnknownLibraryIsNotFound() throws Exception {
        spiceDbGrants(true);

        mockMvc.perform(get("/libraries/{id}", Long.MAX_VALUE)).andExpect(status().isNotFound());
    }

    @Test
    @WithMockUser(authorities = "admin")
    void adminUpdatesLibrary() throws Exception {
        final LibraryEntity library = newLibrary();
        final String newName = unique("renamed");

        mockMvc.perform(json(put("/libraries/{id}", library.getId()), new UpdateLibraryRequest(library.getId(), newName, "u2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value(newName));

        assertThat(libraryRepository.findById(library.getId())).hasValueSatisfying(l -> assertThat(l.getUser()).isEqualTo("u2"));
    }

    @Test
    @WithMockUser(authorities = "member")
    void updateLibraryRequiresManagePermissionForNonAdmins() throws Exception {
        final LibraryEntity library = newLibrary();
        final var request = new UpdateLibraryRequest(library.getId(), unique("x"), null);

        spiceDbGrants(false);
        mockMvc.perform(json(put("/libraries/{id}", library.getId()), request)).andExpect(status().isForbidden());

        spiceDbGrants(true);
        mockMvc.perform(json(put("/libraries/{id}", library.getId()), request)).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(authorities = "admin")
    void updateUnknownLibraryIsNotFound() throws Exception {
        mockMvc.perform(json(put("/libraries/{id}", Long.MAX_VALUE), new UpdateLibraryRequest(Long.MAX_VALUE, "x", null)))
                .andExpect(status().isNotFound());
    }
    // endregion

    // region GraphQL
    @Test
    @WithMockUser(authorities = "member")
    void graphQlListsLibrariesSortedByName() {
        final LibraryEntity library = newLibrary();

        final var names = graphQlTester.document("{ libraries { id name } }").execute()
                .errors().verify()
                .path("libraries[*].name").entityList(String.class).get();

        assertThat(names).contains(library.getName()).isSortedAccordingTo(String.CASE_INSENSITIVE_ORDER); // order by lower(name)
    }

    @Test
    @WithMockUser(authorities = "admin")
    void graphQlAdminCreatesUpdatesAndDeletesLibrary() {
        final String name = unique("gql");
        final String id = graphQlTester.document("""
                        mutation($r: CreateLibraryRequest!) { createLibrary(createLibraryRequest: $r) { id name user } }""")
                .variable("r", Map.of("name", name, "user", "boss"))
                .execute().errors().verify()
                .path("createLibrary.name").entity(String.class).isEqualTo(name)
                .path("createLibrary.id").entity(String.class).get();
        assertThat(libraryRepository.findByName(name)).isPresent();

        final String renamed = unique("gql2");
        graphQlTester.document("""
                        mutation($r: UpdateLibraryRequest!) { updateLibrary(updateLibraryRequest: $r) { name } }""")
                .variable("r", Map.of("id", id, "name", renamed))
                .execute().errors().verify()
                .path("updateLibrary.name").entity(String.class).isEqualTo(renamed);

        graphQlTester.document("mutation { deleteLibrary(libraryId: " + id + ") }").execute().errors().verify();
        assertThat(libraryRepository.findById(Long.valueOf(id))).isEmpty();
    }

    @Test
    @WithMockUser(authorities = "member")
    void graphQlMemberCannotCreateLibrary() {
        graphQlTester.document("""
                        mutation { createLibrary(createLibraryRequest: {name: "nope"}) { id } }""")
                .execute()
                .errors().satisfy(errors -> assertThat(errors).isNotEmpty());
    }

    @Test
    @WithMockUser(authorities = "member")
    void graphQlUpdateAndDeleteNeedManagePermission() {
        final LibraryEntity library = newLibrary();
        final String update = "mutation { updateLibrary(updateLibraryRequest: {id: %d, name: \"%s\"}) { id } }".formatted(library.getId(), unique("n"));
        final String delete = "mutation { deleteLibrary(libraryId: %d) }".formatted(library.getId());

        spiceDbGrants(false);
        graphQlTester.document(update).execute().errors().satisfy(e -> assertThat(e).isNotEmpty());
        graphQlTester.document(delete).execute().errors().satisfy(e -> assertThat(e).isNotEmpty());
        assertThat(libraryRepository.findById(library.getId())).isPresent();

        spiceDbGrants(true);
        graphQlTester.document(update).execute().errors().verify();
        graphQlTester.document(delete).execute().errors().verify();
        assertThat(libraryRepository.findById(library.getId())).isEmpty();
    }
    // endregion
}
