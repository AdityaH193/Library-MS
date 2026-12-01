package com.library.dto;

/**
 * Membership totals by role and account state.
 *
 * <p>Role counts can sum to more than {@code totalUsers}: roles are
 * many-to-many, so a head librarian holding LIBRARIAN and ADMIN is counted in
 * both. That is the correct answer to "how many admins are there", not an error.
 */
public record UserAnalytics(
        long totalUsers,
        long totalMembers,
        long totalLibrarians,
        long totalAdmins,
        long activeUsers,
        long suspendedUsers,
        long expiredUsers
) {
}
