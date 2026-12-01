package com.library.dto;

/**
 * A category ranked by borrowing volume.
 *
 * @param bookCount how many titles the category holds, so a high borrow count
 *                  can be read against catalogue size rather than in isolation
 */
public record PopularCategoryDto(
        Long categoryId,
        String categoryName,
        long borrowCount,
        long bookCount
) {
}
