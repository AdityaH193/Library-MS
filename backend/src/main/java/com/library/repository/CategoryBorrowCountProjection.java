package com.library.repository;

/** A category with how many times its books have been borrowed. */
public interface CategoryBorrowCountProjection {

    Long getCategoryId();

    String getCategoryName();

    long getBorrowCount();
}
