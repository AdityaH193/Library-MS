package com.library.dto;

/**
 * Minimal author view nested inside {@link BookResponse}.
 *
 * <p>Exists so a book response can name its author without serialising the whole
 * Author entity (biography included) on every row of a catalogue listing.
 */
public record AuthorSummary(Long id, String fullName) {
}
