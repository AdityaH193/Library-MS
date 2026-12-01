package com.library.entity;

/**
 * The catalogue item types, as the REST API names them.
 *
 * <p>Exists so a client can choose a type without knowing Java class names, and
 * so the choice is validated by Jackson and Bean Validation like any other enum
 * rather than by a string comparison in the service.
 *
 * <p>The values match the {@code @DiscriminatorValue} of each subclass, which
 * is what keeps the API vocabulary and the stored {@code item_type} column in
 * step.
 */
public enum BookItemType {

    /** Ordinary circulating stock. The default, and what every existing title is. */
    GENERAL,

    /** Consult-in-library only: dictionaries, atlases, rare and archive material. */
    REFERENCE,

    /** Course reserve and high-demand titles: short loan, no renewal, higher fine. */
    SHORT_LOAN;

    /** Builds the right entity for a type, so no caller has to switch on it twice. */
    public Book newBook(String title, String isbn, Author author, Category category) {
        return switch (this) {
            case GENERAL -> new GeneralBook(title, isbn, author, category);
            case REFERENCE -> new ReferenceBook(title, isbn, author, category);
            case SHORT_LOAN -> new ShortLoanBook(title, isbn, author, category);
        };
    }
}
