package com.library.entity.enums;

/** Whether an account is currently entitled to borrow. */
public enum UserStatus {
    /** In good standing. */
    ACTIVE,
    /** Blocked by staff, e.g. for unpaid fines. */
    SUSPENDED,
    /** Membership period has lapsed and needs renewal. */
    EXPIRED
}
