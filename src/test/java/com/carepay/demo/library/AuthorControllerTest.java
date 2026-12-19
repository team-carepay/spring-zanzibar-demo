package com.carepay.demo.library;

import java.util.List;
import java.util.Optional;

import com.carepay.demo.exception.NotFoundException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthorControllerTest {
    @Mock
    AuthorRepository authorRepository;
    @Mock
    AuthorMapper authorMapper;
    @InjectMocks
    AuthorController controller;

    private final AuthorEntity entity = AuthorEntity.builder().id(2L).user("u").build();
    private final Author response = new Author(2L, "f", "l", "u", null);

    @Test
    void authorsAreSortedByLastNameAndMapped() {
        when(authorRepository.findAll(Sort.by("lastName").ascending())).thenReturn(List.of(entity));
        when(authorMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.authors()).containsExactly(response);
    }

    @Test
    void createAndAddAuthorMapSaveAndRespond() {
        final var request = new CreateAuthorRequest("f", "l", "u", null);
        when(authorMapper.fromCreateAuthorRequest(request)).thenReturn(entity);
        when(authorRepository.save(entity)).thenReturn(entity);
        when(authorMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.createAuthor(request)).isSameAs(response);
        assertThat(controller.addAuthor(request)).isSameAs(response);
    }

    @Test
    void updateAuthorByGraphQlAndRest() {
        final var request = new UpdateAuthorRequest(2L, "f", "l", "u", "bio");
        when(authorRepository.findById(2L)).thenReturn(Optional.of(entity));
        when(authorMapper.updateAuthor(entity, request)).thenReturn(entity);
        when(authorMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.updateAuthor(request)).isSameAs(response);
        assertThat(controller.updateAuthor(2L, request)).isSameAs(response);
    }

    @Test
    void updateUnknownAuthorThrowsNotFound() {
        when(authorRepository.findById(9L)).thenReturn(Optional.empty());
        final var request = new UpdateAuthorRequest(9L, "f", "l", "u", null);

        assertThatThrownBy(() -> controller.updateAuthor(request)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> controller.updateAuthor(9L, request)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteAuthorDelegatesToRepository() {
        controller.deleteAuthor(2L);

        verify(authorRepository).deleteById(2L);
    }

    @Test
    void listAuthorsMapsPage() {
        final var pageable = PageRequest.of(0, 10);
        when(authorRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(entity), pageable, 1));
        when(authorMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.listAuthors(pageable).getContent()).containsExactly(response);
    }

    @Test
    void getAuthorReturnsResponseOrThrowsNotFound() {
        when(authorRepository.findById(2L)).thenReturn(Optional.of(entity));
        when(authorRepository.findById(3L)).thenReturn(Optional.empty());
        when(authorMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.getAuthor(2L)).isSameAs(response);
        assertThatThrownBy(() -> controller.getAuthor(3L)).isInstanceOf(NotFoundException.class);
    }
}
