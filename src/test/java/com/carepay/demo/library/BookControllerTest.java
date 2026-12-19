package com.carepay.demo.library;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.carepay.demo.exception.NotFoundException;
import com.carepay.demo.security.ZanzibarClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.ScrollPosition;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.Window;
import org.springframework.graphql.data.query.ScrollSubrange;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookControllerTest {
    @Mock
    BookRepository bookRepository;
    @Mock
    BookMapper bookMapper;
    @Mock
    ZanzibarClient zanzibarClient;
    @InjectMocks
    BookController controller;

    private final BookEntity entity = BookEntity.builder().id(7L).title("t").build();
    private final Book response = new Book(7L, "t", null, 1L, 2L);

    @Test
    void allbooksUsesDefaultLimit20AndTitleSort() {
        final var window = Window.from(List.of(entity), ScrollPosition::offset, false);
        when(bookRepository.findAllBy(any(), any(), any())).thenReturn(window);
        when(bookMapper.toResponse(entity)).thenReturn(response);

        final var result = controller.allbooks(ScrollSubrange.create(null, null, true));

        assertThat(result.getContent()).containsExactly(response);
        final var limit = ArgumentCaptor.forClass(Limit.class);
        final var sort = ArgumentCaptor.forClass(Sort.class);
        verify(bookRepository).findAllBy(eq(ScrollPosition.offset()), limit.capture(), sort.capture());
        assertThat(limit.getValue()).isEqualTo(Limit.of(20));
        assertThat(sort.getValue()).isEqualTo(Sort.by("title").ascending());
    }

    @Test
    void allbooksHonoursRequestedCountAndPosition() {
        when(bookRepository.findAllBy(any(), any(), any())).thenReturn(Window.from(List.of(), ScrollPosition::offset, false));
        final var position = ScrollPosition.offset(4);

        controller.allbooks(ScrollSubrange.create(position, 3, true));

        verify(bookRepository).findAllBy(eq(position), eq(Limit.of(3)), any()); // offset positions are exclusive (Spring Data 4): 'after' 4 starts at 5
    }

    @Test
    void authorbooksOnlyQueriesBooksTheUserMayView() {
        when(zanzibarClient.getAllowedResources("book", "view")).thenReturn(Set.of("5"));
        when(bookRepository.findAllByIdIn(any(), any(), any(), any())).thenReturn(Window.from(List.of(entity), ScrollPosition::offset, false));
        when(bookMapper.toResponse(entity)).thenReturn(response);

        final var result = controller.authorbooks(ScrollSubrange.create(null, null, true));

        assertThat(result.getContent()).containsExactly(response);
        verify(bookRepository).findAllByIdIn(eq(List.of(5L)), any(), any(), any());
    }

    @Test
    void createBookMapsSavesAndReturnsResponse() {
        final var request = new CreateBookRequest("t", "d", 1L, "a");
        when(bookMapper.fromCreateBookRequest(request)).thenReturn(entity);
        when(bookRepository.save(entity)).thenReturn(entity);
        when(bookMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.createBook(request)).isSameAs(response);
        assertThat(controller.addBook(request)).isSameAs(response);
    }

    @Test
    void updateBookAppliesRequestToExistingBook() {
        final var request = new UpdateBookRequest(7L, "new", "d", null);
        when(bookRepository.findById(7L)).thenReturn(Optional.of(entity));
        when(bookMapper.updateBook(entity, request)).thenReturn(entity);
        when(bookMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.updateBook(request)).isSameAs(response);
    }

    @Test
    void updateBookThrowsNotFoundForUnknownId() {
        when(bookRepository.findById(9L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.updateBook(new UpdateBookRequest(9L, "x", null, null))).isInstanceOf(NotFoundException.class);
        verifyNoInteractions(bookMapper);
    }

    @Test
    void deleteBookDelegatesToRepository() {
        controller.deleteBook(7L);

        verify(bookRepository).deleteById(7L);
    }

    @Test
    void listBooksMapsPage() {
        final var pageable = PageRequest.of(0, 5);
        when(bookRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(entity), pageable, 1));
        when(bookMapper.toResponse(entity)).thenReturn(response);

        assertThat(controller.listBooks(pageable).getContent()).containsExactly(response);
    }

    @Test
    void getBookReturnsResponseOrThrowsNotFound() {
        when(bookMapper.toResponse(entity)).thenReturn(response);
        when(bookRepository.findById(7L)).thenReturn(Optional.of(entity));
        when(bookRepository.findById(8L)).thenReturn(Optional.empty());

        assertThat(controller.getBook(7L)).isSameAs(response);
        assertThatThrownBy(() -> controller.getBook(8L)).isInstanceOf(NotFoundException.class);
    }
}
