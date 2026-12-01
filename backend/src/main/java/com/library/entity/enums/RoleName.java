package com.library.entity.enums;

/**
 * The three actor types in the system.
 *
 * <p>Stored as the {@code name} of a {@code Role} row rather than as a column on
 * {@code User}, so a user can hold several roles at once.
 */
public enum RoleName {
    /** Full control: user management and system configuration. */
    ADMIN,
    /** Day-to-day desk operations: issue, return, manage the catalogue. */
    LIBRARIAN,
    /** Borrows books, reserves titles, pays fines. */
    MEMBER
}
