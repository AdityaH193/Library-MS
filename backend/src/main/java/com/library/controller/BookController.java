package com.library.controller;

import com.library.dto.BookRequest;
import com.library.dto.BookResponse;
import com.library.dto.PagedResponse;
import com.library.service.BookSearchService;
import com.library.service.BookService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * REST endpoints for catalogue management.
 *
 * <p>Deliberately thin. Each method does three things and no more: accept the
 * request, delegate to {@link BookService}, and map the result onto an HTTP
 * status. There is no business logic and no repository access here, so the rules
 * stay testable without spinning up a web server.
 *
 * <p>Notice there is no try/catch anywhere. Exceptions thrown by the service are
 * translated centrally by {@code GlobalExceptionHandler}, which keeps error
 * formatting out of every single endpoint.
 *
 * <p>{@code @RestController} combines {@code @Controller} with
 * {@code @ResponseBody}, so return values are serialised straight to JSON rather
 * than resolved as view names.
 */
@RestController
@RequestMapping("/api/books")
public class BookController {

    private final BookService bookService;
    private final BookSearchService bookSearchService;

    public BookController(BookService bookService, BookSearchService bookSearchService) {
        this.bookService = bookService;
        this.bookSearchService = bookSearchService;
    }

    /**
     * GET /api/books/search - paged, filtered, sorted catalogue search.
     *
     * <p>One endpoint for every combination of filters. Each parameter is
     * optional; an absent one is simply not applied, so this serves both a text
     * search and a pure filtered browse.
     *
     * <pre>
     *   /api/books/search?q=algorithms
     *   /api/books/search?category=Fantasy&available=true
     *   /api/books/search?authorName=austen&sort=year,desc
     *   /api/books/search?yearFrom=2000&yearTo=2020&page=1&size=10&sort=newest
     * </pre>
     *
     * <p>Sits ABOVE {@code @GetMapping("/{id}")} in this class only for
     * readability - Spring matches the literal path "search" ahead of the
     * {id} template regardless of declaration order, so /search is never
     * mistaken for a book id.
     *
     * @param sort title | year | id, each optionally ",asc"/",desc", or the
     *             aliases newest | oldest. Anything else returns 400 rather
     *             than being passed to the database.
     */
    @GetMapping("/search")
    public ResponseEntity<PagedResponse<BookResponse>> search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) Long authorId,
            @RequestParam(required = false) String authorName,
            @RequestParam(required = false) Boolean available,
            @RequestParam(required = false) Integer yearFrom,
            @RequestParam(required = false) Integer yearTo,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort) {

        return ResponseEntity.ok(bookSearchService.search(
                q, categoryId, category, authorId, authorName,
                available, yearFrom, yearTo, page, size, sort));
    }

    /** GET /api/books -> 200 with the full catalogue (200 with [] when empty). */
    @GetMapping
    public ResponseEntity<List<BookResponse>> getAllBooks() {
        return ResponseEntity.ok(bookService.getAllBooks());
    }

    /** GET /api/books/{id} -> 200, or 404 if no such book. */
    @GetMapping("/{id}")
    public ResponseEntity<BookResponse> getBookById(@PathVariable Long id) {
        return ResponseEntity.ok(bookService.getBookById(id));
    }

    /**
     * POST /api/books -> 201 Created, or 400 on validation failure, or 409 on a
     * duplicate ISBN.
     *
     * <p>{@code @Valid} is what actually triggers Bean Validation on the body.
     * Without it the constraints on {@link BookRequest} are silently ignored -
     * the annotations are only declarations; this is what enforces them.
     *
     * <p>201 carries a {@code Location} header pointing at the new resource,
     * which is the correct REST convention for creation and saves the client
     * from having to construct the URL itself.
     */
    @PostMapping
    public ResponseEntity<BookResponse> createBook(@Valid @RequestBody BookRequest request,
                                                   UriComponentsBuilder uriBuilder) {
        BookResponse created = bookService.createBook(request);

        URI location = uriBuilder.path("/api/books/{id}")
                .buildAndExpand(created.id())
                .toUri();

        return ResponseEntity.created(location).body(created);
    }

    /** PUT /api/books/{id} -> 200 with the updated book, or 404, or 409. */
    @PutMapping("/{id}")
    public ResponseEntity<BookResponse> updateBook(@PathVariable Long id,
                                                   @Valid @RequestBody BookRequest request) {
        return ResponseEntity.ok(bookService.updateBook(id, request));
    }

    /**
     * DELETE /api/books/{id} -> 204 No Content, or 404.
     *
     * <p>204 rather than 200: the deletion succeeded and there is deliberately
     * no body to return.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteBook(@PathVariable Long id) {
        bookService.deleteBook(id);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
