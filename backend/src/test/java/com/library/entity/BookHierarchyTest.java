package com.library.entity;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The hierarchy's behaviour, with no Spring and no database in the way.
 *
 * <p>What is actually being tested is dispatch: the same call, made through the
 * same {@link Book} reference, producing different lending terms because a
 * different subclass answered it. If {@code loanPolicy} were a field, a flag or
 * a switch on {@code item_type}, the polymorphic loop in
 * {@link Dispatch#oneLoopHandlesEveryType()} could not exist.
 */
@DisplayName("Book hierarchy")
class BookHierarchyTest {

    /** The library-wide terms these tests start from. */
    private static final LoanPolicy STANDARD =
            new LoanPolicy(true, true, 14, 2, new BigDecimal("5.00"));

    private static final Author AUTHOR = new Author("Test", "Author");
    private static final Category CATEGORY = new Category("Test Category");

    // ==================================================================
    //  POLYMORPHIC DISPATCH
    // ==================================================================

    @Nested
    @DisplayName("polymorphic dispatch")
    class Dispatch {

        @Test
        @DisplayName("one loop over Book references yields three different policies")
        void oneLoopHandlesEveryType() {
            List<Book> catalogue = List.of(
                    new GeneralBook("General", "9780000000001", AUTHOR, CATEGORY),
                    new ReferenceBook("Reference", "9780000000002", AUTHOR, CATEGORY),
                    new ShortLoanBook("Short loan", "9780000000003", AUTHOR, CATEGORY));

            // The caller holds Book, never a subclass, and never asks what it is.
            List<LoanPolicy> policies = catalogue.stream()
                    .map(book -> book.loanPolicy(STANDARD))
                    .toList();

            assertThat(policies).containsExactly(
                    new LoanPolicy(true, true, 14, 2, new BigDecimal("5.00")),
                    new LoanPolicy(false, false, 14, 2, new BigDecimal("5.00")),
                    new LoanPolicy(true, true, 3, 0, new BigDecimal("15.00")));
        }

        @Test
        @DisplayName("Book cannot be instantiated directly")
        void baseTypeIsAbstract() {
            // Abstraction with teeth: there is no such thing as "just a book" in
            // this catalogue, so no caller can create one without deciding what
            // kind of material it is.
            assertThat(java.lang.reflect.Modifier.isAbstract(Book.class.getModifiers()))
                    .isTrue();
        }

        @Test
        @DisplayName("each subtype reports its own API name")
        void itemTypeIsSelfReported() {
            assertThat(new GeneralBook("g", "1", AUTHOR, CATEGORY).itemType())
                    .isEqualTo(BookItemType.GENERAL);
            assertThat(new ReferenceBook("r", "2", AUTHOR, CATEGORY).itemType())
                    .isEqualTo(BookItemType.REFERENCE);
            assertThat(new ShortLoanBook("s", "3", AUTHOR, CATEGORY).itemType())
                    .isEqualTo(BookItemType.SHORT_LOAN);
        }

        @Test
        @DisplayName("the enum builds the matching class for every value")
        void factoryCoversEveryType() {
            // Guards the one place that maps a type to a class: a new enum
            // constant without a branch fails to compile, and a mismatched
            // branch fails here.
            for (BookItemType type : BookItemType.values()) {
                Book built = type.newBook("t", "9780000000009", AUTHOR, CATEGORY);
                assertThat(built.itemType())
                        .as("factory for %s must build a matching entity", type)
                        .isEqualTo(type);
            }
        }
    }

    // ==================================================================
    //  THE POLICIES THEMSELVES
    // ==================================================================

    @Nested
    @DisplayName("GeneralBook")
    class General {

        @Test
        @DisplayName("takes the library's standard terms unchanged")
        void passesStandardThrough() {
            LoanPolicy policy = new GeneralBook("g", "1", AUTHOR, CATEGORY)
                    .loanPolicy(STANDARD);

            // This is what makes the hierarchy safe to introduce on a live
            // catalogue: every pre-existing title loads as a GeneralBook and
            // behaves exactly as it did before.
            assertThat(policy).isEqualTo(STANDARD);
        }
    }

    @Nested
    @DisplayName("ReferenceBook")
    class Reference {

        @Test
        @DisplayName("cannot be borrowed")
        void notBorrowable() {
            assertThat(new ReferenceBook("r", "1", AUTHOR, CATEGORY)
                    .loanPolicy(STANDARD).borrowable()).isFalse();
        }

        @Test
        @DisplayName("cannot be reserved either")
        void notReservable() {
            // A hold is a queue for a loan. Queuing for something that can never
            // be lent would be a promise the system could not keep.
            assertThat(new ReferenceBook("r", "1", AUTHOR, CATEGORY)
                    .loanPolicy(STANDARD).reservable()).isFalse();
        }

        @Test
        @DisplayName("still carries loan figures, which simply never apply")
        void retainsInertFigures() {
            LoanPolicy policy = new ReferenceBook("r", "1", AUTHOR, CATEGORY)
                    .loanPolicy(STANDARD);

            assertThat(policy.loanPeriodDays()).isEqualTo(14);
            assertThat(policy.finePerDay()).isEqualByComparingTo("5.00");
        }
    }

    @Nested
    @DisplayName("ShortLoanBook")
    class ShortLoan {

        @Test
        @DisplayName("shortens the loan, removes renewals and triples the fine")
        void appliesAllThreeLevers() {
            LoanPolicy policy = new ShortLoanBook("s", "1", AUTHOR, CATEGORY)
                    .loanPolicy(STANDARD);

            assertThat(policy.borrowable()).isTrue();
            assertThat(policy.loanPeriodDays()).isEqualTo(3);
            assertThat(policy.maxRenewals()).isZero();
            assertThat(policy.finePerDay()).isEqualByComparingTo("15.00");
        }

        @Test
        @DisplayName("the fine is a multiple of the CONFIGURED rate, not a literal")
        void fineTracksConfiguration() {
            // Retuning library.fine.per-day has to move every collection. If the
            // multiplier were replaced by a hardcoded amount, this would fail.
            LoanPolicy cheaperLibrary =
                    new LoanPolicy(true, true, 14, 2, new BigDecimal("2.00"));

            assertThat(new ShortLoanBook("s", "1", AUTHOR, CATEGORY)
                    .loanPolicy(cheaperLibrary).finePerDay())
                    .isEqualByComparingTo("6.00");
        }

        @Test
        @DisplayName("stays reservable - it circulates, just briefly")
        void remainsReservable() {
            assertThat(new ShortLoanBook("s", "1", AUTHOR, CATEGORY)
                    .loanPolicy(STANDARD).reservable()).isTrue();
        }
    }

    // ==================================================================
    //  ENCAPSULATION
    // ==================================================================

    @Nested
    @DisplayName("encapsulation")
    class Encapsulation {

        @Test
        @DisplayName("copies cannot be added by mutating the exposed list")
        void copyListIsUnmodifiable() {
            Book book = new GeneralBook("g", "1", AUTHOR, CATEGORY);

            // Appending directly would leave BookCopy.book null and produce a
            // copy belonging to no title. addCopy() sets both sides.
            assertThat(book.getCopies()).isUnmodifiable();
        }

        @Test
        @DisplayName("addCopy wires both sides of the association")
        void addCopyMaintainsBothSides() {
            Book book = new GeneralBook("g", "1", AUTHOR, CATEGORY);
            BookCopy copy = new BookCopy("ACC-1");

            book.addCopy(copy);

            assertThat(book.getCopies()).containsExactly(copy);
            assertThat(copy.getBook()).isSameAs(book);
        }
    }
}
