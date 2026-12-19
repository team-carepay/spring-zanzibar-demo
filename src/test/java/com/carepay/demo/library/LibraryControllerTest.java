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
class LibraryControllerTest {
    @Mock
    LibraryRepository libraryRepository;
    @Mock
    LibraryMapper libraryMapper;
    @InjectMocks
    LibraryController controller;

    private final LibraryEntity entity = LibraryEntity.builder().name("n").build();
    private final Library response = new Library(3L, "n", "u");

    @Test
    void librariesAreSortedByName() {
        when(libraryRepository.findAll(Sort.by(Sort.Order.asc("name").ignoreCase()))).thenReturn(List.of(entity));
        when(libraryMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.libraries()).containsExactly(response);
    }

    @Test
    void createAndAddLibraryMapSaveAndRespond() {
        final var request = new CreateLibraryRequest("n", "u", null);
        when(libraryMapper.fromCreateLibraryRequest(request)).thenReturn(entity);
        when(libraryRepository.save(entity)).thenReturn(entity);
        when(libraryMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.createLibrary(request)).isSameAs(response);
        assertThat(controller.addLibrary(request)).isSameAs(response);
    }

    @Test
    void updateLibraryByGraphQlAndRest() {
        final var request = new UpdateLibraryRequest(3L, "n2", "u");
        when(libraryRepository.findById(3L)).thenReturn(Optional.of(entity));
        when(libraryMapper.updateLibrary(entity, request)).thenReturn(entity);
        when(libraryMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.updateLibrary(request)).isSameAs(response);
        assertThat(controller.updateLibrary(3L, request)).isSameAs(response);
    }

    @Test
    void updateUnknownLibraryThrowsNotFound() {
        when(libraryRepository.findById(9L)).thenReturn(Optional.empty());
        final var request = new UpdateLibraryRequest(9L, "n", null);

        assertThatThrownBy(() -> controller.updateLibrary(request)).isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> controller.updateLibrary(9L, request)).isInstanceOf(NotFoundException.class);
    }

    @Test
    void deleteLibraryDelegatesToRepository() {
        controller.deleteLibrary(3L);

        verify(libraryRepository).deleteById(3L);
    }

    @Test
    void listLibrariesReturnsPage() {
        final var pageable = PageRequest.of(1, 2);
        final var page = new PageImpl<>(List.of(entity), pageable, 3);
        when(libraryRepository.findAll(pageable)).thenReturn(page);
        when(libraryMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.listLibraries(pageable).getContent()).containsExactly(response);
    }

    @Test
    void getLibraryReturnsResponseOrThrowsNotFound() {
        when(libraryMapper.toResponse(entity)).thenReturn(response);
        when(libraryRepository.findById(3L)).thenReturn(Optional.of(entity));
        when(libraryRepository.findById(4L)).thenReturn(Optional.empty());

        assertThat(controller.getLibrary(3L)).isSameAs(response);
        assertThatThrownBy(() -> controller.getLibrary(4L)).isInstanceOf(NotFoundException.class);
    }
}
