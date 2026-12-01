package com.library.dto;

import com.library.entity.BookItemType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Incoming payload for creating or updating a book.
 *
 * <p>Separate from the {@code Book} entity on purpose. If a controller accepted
 * the entity directly, a caller could POST {@code {"id": 7}} and overwrite an
 * unrelated row, or send a whole nested {@code copies} array and mass-assign
 * physical inventory through what is meant to be a catalogue endpoint. A request
 * DTO makes the writable surface explicit: these six fields, nothing else.
 *
 * <p>Relationships arrive as plain IDs rather than nested objects, because the
 * client is selecting an existing author and category, not creating them.
 */
public record BookRequest(

        @NotBlank(message = "Title is required")
        @Size(max = 255, message = "Title must not exceed 255 characters")
        String title,

        @NotBlank(message = "ISBN is required")
        @Pattern(
                regexp = "^(?:97[89][- ]?)?(?:[0-9][- ]?){9}[0-9Xx]$",
                message = "ISBN must be a valid 10- or 13-digit ISBN"
        )
        String isbn,

        @Size(max = 2000, message = "Description must not exceed 2000 characters")
        String description,

        // 1450 is roughly the Gutenberg press; anything earlier is a typo rather
        // than a printed book. The upper bound allows for scheduled publications.
        @NotNull(message = "Publication year is required")
        @Min(value = 1450, message = "Publication year must be 1450 or later")
        @Max(value = 2100, message = "Publication year must not be after 2100")
        Integer publicationYear,

        @NotNull(message = "Author ID is required")
        Long authorId,

        @NotNull(message = "Category ID is required")
        Long categoryId,

        /*
         * Optional, and defaulting to GENERAL is what keeps this change
         * backward compatible: every request written before the hierarchy
         * existed - including every call the React client makes today - still
         * describes an ordinary circulating book and still works untouched.
         */
        BookItemType itemType
) {

    /** The requested type, or ordinary circulating stock when unspecified. */
    public BookItemType itemTypeOrDefault() {
        return itemType == null ? BookItemType.GENERAL : itemType;
    }
}
