package com.library.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request to add one physical copy to an existing title.
 *
 * <p>There is no {@code status} field. A newly acquired copy always starts
 * AVAILABLE; letting the caller choose would allow a copy to be created already
 * marked BORROWED, with no loan record saying who has it - exactly the
 * inconsistency that makes availability counts untrustworthy.
 *
 * @param bookId          the title this object is a copy of
 * @param accessionNumber the library's own inventory number, stamped inside the
 *                        cover. Distinct from the book's ISBN: an ISBN
 *                        identifies the EDITION and is shared by every copy
 *                        worldwide, whereas this identifies THIS object in THIS
 *                        library, and is therefore unique.
 */
public record BookCopyRequest(

        @NotNull(message = "Book ID is required")
        Long bookId,

        @NotBlank(message = "Accession number is required")
        @Size(max = 50, message = "Accession number must not exceed 50 characters")
        @Pattern(regexp = "^[A-Za-z0-9][A-Za-z0-9/-]*$",
                 message = "Accession number may contain only letters, digits, '-' and '/'")
        String accessionNumber
) {
}
