package com.library.controller;

import com.library.dto.BookCopyRequest;
import com.library.dto.BookCopyResponse;
import com.library.dto.BookCopyStatusRequest;
import com.library.service.BookCopyService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.List;

/**
 * Physical inventory management. Librarian and admin only.
 *
 * <p><b>Why these routes live under {@code /api/copies} and not
 * {@code /api/books/{id}/copies}.</b> Nesting them under books would look more
 * RESTful, but {@code SecurityConfig} grants {@code GET /api/books/**} to any
 * authenticated user while restricting {@code /api/copies/**} to staff. Nesting
 * would therefore silently expose copy-level inventory - accession numbers, which
 * objects are damaged or lost - to every member. Members already get what they
 * need from the availability counts on the book response.
 *
 * <p>Authorisation is enforced twice: the {@code /api/copies/**} URL rule plus the
 * class-level {@code @PreAuthorize} below, so loosening the URL rule during a
 * later refactor cannot quietly open these endpoints.
 */
@RestController
@RequestMapping("/api/copies")
@PreAuthorize("hasAnyRole('LIBRARIAN','ADMIN')")
public class BookCopyController {

    private final BookCopyService bookCopyService;

    public BookCopyController(BookCopyService bookCopyService) {
        this.bookCopyService = bookCopyService;
    }

    /**
     * GET /api/copies -> the whole inventory.
     * GET /api/copies?bookId=5 -> copies of one title.
     *
     * <p>An optional filter rather than two endpoints: the shape of the response
     * is identical, and only the row set differs.
     */
    @GetMapping
    public ResponseEntity<List<BookCopyResponse>> list(
            @RequestParam(required = false) Long bookId) {
        return ResponseEntity.ok(bookId == null
                ? bookCopyService.getAllCopies()
                : bookCopyService.getCopiesForBook(bookId));
    }

    /** GET /api/copies/{id} -> 200, or 404. */
    @GetMapping("/{id}")
    public ResponseEntity<BookCopyResponse> getById(@PathVariable Long id) {
        return ResponseEntity.ok(bookCopyService.getCopyById(id));
    }

    /**
     * POST /api/copies -> 201 with a Location header.
     *
     * <p>Records a newly acquired physical object. Returns 404 for an unknown
     * book and 409 for an accession number already in use.
     */
    @PostMapping
    public ResponseEntity<BookCopyResponse> addCopy(
            @Valid @RequestBody BookCopyRequest request,
            UriComponentsBuilder uriBuilder) {

        BookCopyResponse created = bookCopyService.addCopy(request);

        URI location = uriBuilder.path("/api/copies/{id}")
                .buildAndExpand(created.id())
                .toUri();

        return ResponseEntity.created(location).body(created);
    }

    /**
     * PATCH /api/copies/{id}/status -> 200, or 409 when a rule blocks it.
     *
     * <p>PATCH rather than PUT: this changes one field, and a PUT would imply the
     * caller is replacing the whole copy - inviting a client to send an
     * accession number or book ID that silently reassigns the object.
     *
     * <p>This is also the "deactivate" path. Withdrawing a copy that has loan
     * history means setting MAINTENANCE, DAMAGED or LOST, which takes it out of
     * circulation while preserving the borrowing records that reference it.
     */
    @PatchMapping("/{id}/status")
    public ResponseEntity<BookCopyResponse> updateStatus(
            @PathVariable Long id,
            @Valid @RequestBody BookCopyStatusRequest request) {
        return ResponseEntity.ok(bookCopyService.updateStatus(id, request.status()));
    }

    /**
     * DELETE /api/copies/{id} -> 204, or 409 if the copy has been lent.
     *
     * <p>Hard deletion is deliberately narrow: it exists for a copy entered in
     * error, never for one with history. See {@code BookCopyService.deleteCopy}.
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        bookCopyService.deleteCopy(id);
        return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
    }
}
