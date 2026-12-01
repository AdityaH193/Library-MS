package com.library.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.DiscriminatorColumn;
import jakarta.persistence.DiscriminatorType;
import jakarta.persistence.Id;
import jakarta.persistence.Inheritance;
import jakarta.persistence.InheritanceType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.util.ArrayList;
import java.util.List;

/**
 * A bibliographic record: the <em>title</em>, not a physical object.
 *
 * <p>"Clean Code" is ONE Book row no matter whether the library owns zero copies
 * or fifty. Everything here is a fact about the published work: title, ISBN,
 * author, year. Nothing here describes condition or availability, because those
 * belong to individual objects on a shelf - see {@link BookCopy}.
 *
 * <p>Note what is absent: there is no {@code quantity} or {@code availableCount}
 * column. Such counters must be hand-maintained on every loan and return, and
 * they drift out of step with reality the first time an update is missed.
 * Availability is instead COUNTED from {@link #copies}, so it cannot be wrong.
 */
@Entity
@Table(name = "books")
/*
 * SINGLE_TABLE, and the choice is forced by the data rather than by taste.
 *
 * JOINED would be the tidier model on a blank database - each subtype owning
 * its own columns, NOT NULL where it means it. It cannot be adopted here: the
 * catalogue already holds rows, ddl-auto=update would create the child tables
 * empty, and every existing title would then have a parent row with no child
 * row and fail to load. There is no migration tool in this project to backfill
 * them.
 *
 * SINGLE_TABLE leaves the books table exactly as it is and adds one
 * discriminator column. It also adds no joins, which is what keeps the search
 * Specifications, the TF-IDF indexing query and every analytics GROUP BY
 * generating the same SQL they generated before the hierarchy existed.
 *
 * The cost is the usual one: a column belonging to one subtype must be
 * nullable at the table level. No subtype declares its own persistent state
 * today, so nothing is paying that cost yet.
 */
@Inheritance(strategy = InheritanceType.SINGLE_TABLE)
/*
 * DEFAULT 'GENERAL' is the migration.
 *
 * MySQL fills the new column for existing rows when ALTER TABLE adds it, so
 * the 29 titles already catalogued become GeneralBook without anyone running
 * a script. DataBootstrap repeats the backfill defensively at startup, because
 * a row with no discriminator is a row Hibernate cannot turn back into an
 * object - the failure mode is the catalogue disappearing, so it is worth
 * guarding twice.
 */
@DiscriminatorColumn(name = "item_type", discriminatorType = DiscriminatorType.STRING,
                     length = 20, columnDefinition = "varchar(20) default 'GENERAL'")
public abstract class Book {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String title;

    /**
     * International Standard Book Number - the global identifier for an edition.
     * UNIQUE because two different Book rows sharing an ISBN means the catalogue
     * has a duplicate, which splits copies across both records.
     */
    @Column(nullable = false, unique = true, length = 20)
    private String isbn;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "publication_year")
    private Integer publicationYear;

    /*
     * MANY books -> ONE author.
     *
     * LAZY (the default for @ManyToOne is EAGER, which we deliberately override):
     * with EAGER, loading 100 books fires an extra author SELECT for each one -
     * the classic N+1 problem. LAZY fetches the author only when actually read.
     *
     * No cascade: deleting a book must never delete the author, who may well
     * have other books in the catalogue.
     *
     * nullable = false: a catalogue entry with no author is not a usable record,
     * so the rule is enforced by the database, not just by application code.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "author_id", nullable = false)
    private Author author;

    /* MANY books -> ONE category. Same reasoning as author. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private Category category;

    /*
     * ONE book -> MANY physical copies.
     *
     * mappedBy = "book": BookCopy owns the relationship. The foreign key column
     * book_id lives on the book_copies table, which is the only sane place for
     * it - the "many" side always holds the FK.
     *
     * cascade = ALL + orphanRemoval = true is correct HERE SPECIFICALLY, and is
     * the only place in this schema using it. A copy is meaningless without its
     * book, so a Book genuinely owns the lifecycle of its copies: delete the
     * book and its copies must go too, or the table fills with orphan rows.
     * This reasoning does NOT extend to users, borrowings or fines, which have
     * independent lifecycles and therefore get no cascade at all.
     */
    @OneToMany(mappedBy = "book", cascade = CascadeType.ALL, orphanRemoval = true,
               fetch = FetchType.LAZY)
    private List<BookCopy> copies = new ArrayList<>();

    protected Book() {
        // Required no-arg constructor for JPA.
    }

    protected Book(String title, String isbn, Author author, Category category) {
        this.title = title;
        this.isbn = isbn;
        this.author = author;
        this.category = category;
    }

    /**
     * Keeps both sides of the Book/BookCopy association in step.
     *
     * <p>Setting only one side leaves the in-memory object graph inconsistent
     * until the persistence context is cleared and reloaded - a notorious source
     * of "my change did not save" bugs. Always add copies through this method.
     */
    /**
     * How this item may be lent, given the library's standard terms.
     *
     * <p>The one genuinely polymorphic operation in the domain, and the reason
     * this class is abstract rather than a concrete row with a type column.
     * {@code BorrowingService} and {@code ReservationService} call it without
     * knowing which subtype answered - there is no {@code instanceof} and no
     * switch on {@code item_type} anywhere in the service layer. Adding a
     * fourth kind of material means adding a class, not editing a decision
     * that lives somewhere else.
     *
     * @param standard the configured library-wide terms
     *                 ({@code library.loan.*}, {@code library.fine.*})
     * @return the terms that actually apply to this item
     */
    public abstract LoanPolicy loanPolicy(LoanPolicy standard);

    /**
     * The API's name for this subtype, matching its discriminator value.
     *
     * <p>Lets a response report its own type without the mapper switching on
     * the concrete class.
     */
    public abstract BookItemType itemType();

    public void addCopy(BookCopy copy) {
        copies.add(copy);
        copy.setBook(this);
    }

    public void removeCopy(BookCopy copy) {
        copies.remove(copy);
        copy.setBook(null);
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getIsbn() {
        return isbn;
    }

    public void setIsbn(String isbn) {
        this.isbn = isbn;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public Integer getPublicationYear() {
        return publicationYear;
    }

    public void setPublicationYear(Integer publicationYear) {
        this.publicationYear = publicationYear;
    }

    public Author getAuthor() {
        return author;
    }

    public void setAuthor(Author author) {
        this.author = author;
    }

    public Category getCategory() {
        return category;
    }

    public void setCategory(Category category) {
        this.category = category;
    }

    /**
     * The physical copies, read-only.
     *
     * <p>An unmodifiable view rather than the live list: adding a copy has to
     * go through {@link #addCopy(BookCopy)}, which sets the other side of the
     * association too. Handing out the mutable list let a caller append to it
     * and leave {@code BookCopy.book} null, producing a copy that belongs to
     * no title until the next flush failed on a NOT NULL constraint.
     */
    public List<BookCopy> getCopies() {
        return java.util.Collections.unmodifiableList(copies);
    }
}
