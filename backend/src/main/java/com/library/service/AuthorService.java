package com.library.service;

import com.library.dto.AuthorRequest;
import com.library.dto.AuthorResponse;
import com.library.entity.Author;
import com.library.exception.BusinessRuleException;
import com.library.exception.DuplicateResourceException;
import com.library.exception.ResourceNotFoundException;
import com.library.recommendation.CatalogChangedEvent;
import com.library.repository.AuthorRepository;
import com.library.repository.BookRepository;
import com.library.repository.IdCountProjection;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Authors as first-class catalogue records.
 *
 * <p>{@code BookRequest} has always required an {@code authorId}, but nothing
 * could create one: authors existed only in the H2 dev seed script. On a real
 * MySQL database that made the catalogue unbuildable - every attempt to add a
 * book failed with AUTHOR_NOT_FOUND and there was no endpoint to fix it. This
 * closes that gap.
 */
@Service
@Transactional(readOnly = true)
public class AuthorService {

    private final AuthorRepository authorRepository;
    private final BookRepository bookRepository;
    private final ApplicationEventPublisher eventPublisher;

    public AuthorService(AuthorRepository authorRepository,
                         BookRepository bookRepository,
                         ApplicationEventPublisher eventPublisher) {
        this.authorRepository = authorRepository;
        this.bookRepository = bookRepository;
        this.eventPublisher = eventPublisher;
    }

    /** Every author, surname first, each with its title count. */
    public List<AuthorResponse> getAll() {
        Map<Long, Long> counts = bookCounts();
        return authorRepository.findAllByOrderByLastNameAscFirstNameAsc()
                .stream()
                .map(author -> toResponse(author, counts.getOrDefault(author.getId(), 0L)))
                .toList();
    }

    public AuthorResponse getById(Long id) {
        return toResponse(load(id), bookRepository.countByAuthorId(id));
    }

    @Transactional
    public AuthorResponse create(AuthorRequest request) {
        String firstName = request.firstName().trim();
        String lastName = request.lastName().trim();

        if (authorRepository.existsByFirstNameIgnoreCaseAndLastNameIgnoreCase(
                firstName, lastName)) {
            throw new DuplicateResourceException(
                    "Author", "name", firstName + " " + lastName);
        }

        Author author = new Author(firstName, lastName);
        author.setBiography(blankToNull(request.biography()));

        Author saved = authorRepository.save(author);
        // The author's name is part of every book's TF-IDF document text.
        eventPublisher.publishEvent(
                new CatalogChangedEvent("author created: " + saved.getId()));
        return toResponse(saved, 0L);
    }

    @Transactional
    public AuthorResponse update(Long id, AuthorRequest request) {
        Author author = load(id);
        String firstName = request.firstName().trim();
        String lastName = request.lastName().trim();

        if (authorRepository.existsByFirstNameIgnoreCaseAndLastNameIgnoreCaseAndIdNot(
                firstName, lastName, id)) {
            throw new DuplicateResourceException(
                    "Author", "name", firstName + " " + lastName);
        }

        author.setFirstName(firstName);
        author.setLastName(lastName);
        author.setBiography(blankToNull(request.biography()));

        // Renaming an author changes the text every one of their books is
        // indexed on, so the model has to be rebuilt.
        eventPublisher.publishEvent(new CatalogChangedEvent("author updated: " + id));
        return toResponse(author, bookRepository.countByAuthorId(id));
    }

    @Transactional
    public void delete(Long id) {
        Author author = load(id);

        /*
         * Book.author is a non-null foreign key, so deleting an author who
         * still has titles would abort on a constraint violation. Refuse it
         * here with a message that says what is in the way.
         */
        long titles = bookRepository.countByAuthorId(id);
        if (titles > 0) {
            throw new BusinessRuleException("AUTHOR_HAS_BOOKS",
                    ("%s has %d title(s) in the catalogue and cannot be deleted. "
                     + "Reassign or remove those books first.")
                            .formatted(author.getFullName(), titles));
        }

        authorRepository.delete(author);
        eventPublisher.publishEvent(new CatalogChangedEvent("author deleted: " + id));
    }

    private Author load(Long id) {
        return authorRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Author", id));
    }

    /** One grouped query for the whole list, rather than a COUNT per author. */
    private Map<Long, Long> bookCounts() {
        Map<Long, Long> counts = new HashMap<>();
        for (IdCountProjection row : bookRepository.countBooksPerAuthor()) {
            counts.put(row.getId(), row.getTotal());
        }
        return counts;
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static AuthorResponse toResponse(Author author, long bookCount) {
        return new AuthorResponse(
                author.getId(),
                author.getFirstName(),
                author.getLastName(),
                author.getFullName(),
                author.getBiography(),
                bookCount);
    }
}
