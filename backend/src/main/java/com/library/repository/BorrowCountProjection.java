package com.library.repository;

/** A book id with how many times it has been borrowed. */
public interface BorrowCountProjection {

    Long getBookId();

    long getBorrowCount();
}
