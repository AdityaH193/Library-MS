package com.library.entity.enums;

/**
 * Lifecycle state of a single physical copy on the shelf.
 *
 * <p>Only {@link #AVAILABLE} copies may be borrowed. Availability of a title is
 * therefore derived by counting its AVAILABLE copies, never stored as a column.
 */
public enum BookCopyStatus {
    /** On the shelf and free to be borrowed. */
    AVAILABLE,
    /** Currently out on loan to a member. */
    BORROWED,
    /** Reported lost; kept on record so the loan history stays intact. */
    LOST,
    /** Physically damaged and withdrawn from circulation. */
    DAMAGED,
    /** Temporarily out of circulation (repair, rebinding, stocktake). */
    MAINTENANCE
}
