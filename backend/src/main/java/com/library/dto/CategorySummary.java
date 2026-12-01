package com.library.dto;

/** Minimal category view nested inside {@link BookResponse}. */
public record CategorySummary(Long id, String name) {
}
