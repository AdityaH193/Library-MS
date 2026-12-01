package com.library.service;

import com.library.dto.AuthorSummary;
import com.library.dto.BookRequest;
import com.library.dto.BookResponse;
import com.library.dto.CategorySummary;
import com.library.entity.Author;
import com.library.entity.Book;
import com.library.entity.BookItemType;
import com.library.entity.LoanPolicy;
import com.library.entity.BookCopy;
import com.library.entity.Category;
import com.library.exception.BusinessRuleException;
import com.library.config.LibraryProperties;
import com.library.exception.DuplicateResourceException;
import com.library.exception.ResourceNotFoundException;
import com.library.repository.AuthorRepository;
import com.library.repository.BookRepository;
import com.library.repository.BorrowingRepository;
import com.library.recommendation.CatalogChangedEvent;
import com.library.repository.CategoryRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Business logic for catalogue management.
 *
 * <p>This layer exists so controllers stay thin and repositories stay dumb. It
 * owns the rules that are neither HTTP concerns (status codes, headers) nor
 * storage concerns (SQL): ISBN uniqueness, resolving author and category IDs
 * into real entities, and converting between entities and DTOs.
 *
 * <p>Written as a concrete class rather than an interface plus a single
 * {@code BookServiceImpl}. An interface with exactly one implementation adds a
 * file and a layer of indirection while removing nothing; Spring proxies
 * concrete classes perfectly well. Extract an interface if and when a second
 * implementation genuinely appears.
 */
@Service
@Transactional(readOnly = true)
public class BookService {

    private final BookRepository bookRepository;
    private final AuthorRepository authorRepository;
    private final CategoryRepository categoryRepository;
    private final BorrowingRepository borrowingRepository;

    /*
     * Publishes CatalogChangedEvent so the cached TF-IDF model is rebuilt
     * after the catalogue changes. An event rather than calling
     * RecommendationService directly, which would be a dependency cycle:
     * that service already depends on BookRepository, and this one would
     * then depend on it.
     */
    private final LibraryProperties properties;
    private final ApplicationEventPublisher eventPublisher;

    /*
     * Constructor injection, not @Autowired on fields.
     *
     * It makes dependencies final (so they cannot be reassigned), makes them
     * obvious to anyone reading the constructor, and lets the class be built in
     * a unit test with plain `new BookService(mockA, mockB, mockC)` - which is
     * exactly what Phase 5's Mockito tests will do. Spring injects a single
     * constructor automatically, so no annotation is needed.
     */
    public BookService(BookRepository bookRepository,
                       AuthorRepository authorRepository,
                       CategoryRepository categoryRepository,
                       BorrowingRepository borrowingRepository,
                       LibraryProperties properties,
                       ApplicationEventPublisher eventPublisher) {
        this.bookRepository = bookRepository;
        this.authorRepository = authorRepository;
        this.categoryRepository = categoryRepository;
        this.borrowingRepository = borrowingRepository;
        this.properties = properties;
        this.eventPublisher = eventPublisher;
    }

    /** Every book in the catalogue. */
    public List<BookResponse> getAllBooks() {
        return bookRepository.findAll()
                .stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * @throws ResourceNotFoundException if no book has that ID, which the
     *         exception handler turns into a 404
     */
    public BookResponse getBookById(Long id) {
        Book book = bookRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Book", id));
        return toResponse(book);
    }

    /**
     * Adds a new bibliographic record.
     *
     * <p>Creates the catalogue entry only - no physical copies. Acquiring copies
     * is a separate act by a librarian, which is precisely the Book/BookCopy
     * distinction at work: a library can catalogue a title it has ordered but
     * not yet received.
     *
     * <p>{@code @Transactional} without readOnly overrides the class-level
     * default, since this method writes.
     */
    @Transactional
    public BookResponse createBook(BookRequest request) {
        if (bookRepository.existsByIsbn(request.isbn())) {
            throw new DuplicateResourceException("Book", "ISBN", request.isbn());
        }

        /*
         * The enum builds the entity, so the only place that knows which class
         * backs which type is BookItemType itself. This service never names a
         * subclass and never switches on one.
         */
        Book book = request.itemTypeOrDefault().newBook(
                request.title(),
                request.isbn(),
                findAuthor(request.authorId()),
                findCategory(request.categoryId())
        );
        book.setDescription(request.description());
        book.setPublicationYear(request.publicationYear());

        Book saved = bookRepository.save(book);
        eventPublisher.publishEvent(
                new CatalogChangedEvent("book created: " + saved.getId()));
        return toResponse(saved);
    }

    /**
     * Replaces the editable fields of an existing book.
     *
     * <p>The entity is loaded and mutated rather than rebuilt, so its copies and
     * generated ID survive. Because the entity is managed inside this
     * transaction, Hibernate's dirty checking writes the UPDATE at commit time -
     * an explicit save() call is not required.
     */
    @Transactional
    public BookResponse updateBook(Long id, BookRequest request) {
        Book book = bookRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Book", id));

        // Excludes this book's own row, or a book could never be saved twice.
        if (bookRepository.existsByIsbnAndIdNot(request.isbn(), id)) {
            throw new DuplicateResourceException("Book", "ISBN", request.isbn());
        }

        /*
         * The item type is fixed once catalogued.
         *
         * JPA writes the discriminator on insert and never updates it - the
         * row's Java class is decided when it is created. Silently ignoring a
         * different itemType would be worse than refusing: the caller would
         * believe a reference book had been moved into circulation when
         * nothing had changed. Reclassifying means withdrawing the record and
         * cataloguing it again.
         */
        BookItemType requested = request.itemTypeOrDefault();
        if (requested != book.itemType()) {
            throw new BusinessRuleException("ITEM_TYPE_IMMUTABLE",
                    ("'%s' is catalogued as %s and its type cannot be changed to %s. "
                     + "Withdraw the record and catalogue it again under the new type.")
                            .formatted(book.getTitle(), book.itemType(), requested));
        }

        book.setTitle(request.title());
        book.setIsbn(request.isbn());
        book.setDescription(request.description());
        book.setPublicationYear(request.publicationYear());
        book.setAuthor(findAuthor(request.authorId()));
        book.setCategory(findCategory(request.categoryId()));

        // Title, description, author and category are all TF-IDF inputs, so an
        // update changes this document AND the catalogue-wide idf weights.
        eventPublisher.publishEvent(new CatalogChangedEvent("book updated: " + id));

        return toResponse(book);
    }

    /**
     * Removes a book and, by cascade, its copies.
     *
     * <p>Existence is checked first so a missing ID produces a clear 404 rather
     * than the silent no-op that {@code deleteById} performs by default.
     */
    @Transactional
    public void deleteBook(Long id) {
        if (!bookRepository.existsById(id)) {
            throw new ResourceNotFoundException("Book", id);
        }

        /*
         * A book owns its copies (cascade + orphanRemoval), so deleting the
         * title deletes the physical copies with it. Any copy that was ever
         * lent is referenced by a borrowings row, and that foreign key would
         * abort the delete mid-transaction as an opaque integrity error.
         *
         * Refuse it here instead, with the reason and the alternative. Loan
         * history is the one thing in this system that must not be silently
         * destroyed - it is what fines, analytics and recommendations are
         * computed from.
         */
        long loans = borrowingRepository.countByBookCopyBookId(id);
        if (loans > 0) {
            throw new BusinessRuleException("BOOK_HAS_BORROWING_HISTORY",
                    ("This title has %d borrowing record(s) across its copies and cannot "
                     + "be deleted without destroying that history. Withdraw its copies "
                     + "from circulation instead (status MAINTENANCE, DAMAGED or LOST).")
                            .formatted(loans));
        }

        bookRepository.deleteById(id);
        eventPublisher.publishEvent(new CatalogChangedEvent("book deleted: " + id));
    }

    private Author findAuthor(Long authorId) {
        return authorRepository.findById(authorId)
                .orElseThrow(() -> new ResourceNotFoundException("Author", authorId));
    }

    private Category findCategory(Long categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category", categoryId));
    }

    /**
     * Entity to response DTO.
     *
     * <p>Kept private and static here because Book is the only entity exposed
     * over HTTP in Phase 1. Once borrowings and users get endpoints too, this
     * should move to a dedicated mapper rather than being copied around.
     */
    /**
     * Standard terms, so a response can report what a given item actually
     * allows rather than restating the library-wide defaults.
     */
    private LoanPolicy standardPolicy() {
        return new LoanPolicy(true, true,
                properties.loan().periodDays(),
                properties.renewal().maxCount(),
                properties.fine().perDay());
    }

    private BookResponse toResponse(Book book) {
        long available = book.getCopies()
                .stream()
                .filter(BookCopy::isAvailable)
                .count();

        LoanPolicy policy = book.loanPolicy(standardPolicy());

        return new BookResponse(
                book.getId(),
                book.getTitle(),
                book.getIsbn(),
                book.getDescription(),
                book.getPublicationYear(),
                new AuthorSummary(book.getAuthor().getId(), book.getAuthor().getFullName()),
                new CategorySummary(book.getCategory().getId(), book.getCategory().getName()),
                book.getCopies().size(),
                available,
                book.itemType().name(),
                policy.borrowable(),
                policy.loanPeriodDays(),
                policy.maxRenewals()
        );
    }
}
