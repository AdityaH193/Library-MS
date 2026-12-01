package com.library.repository;

/**
 * One aggregate row: an entity id and how many books point at it.
 *
 * <p>Shared by the author and category listings so neither has to issue one
 * COUNT query per row - the classic N+1 that turns a 16-category list into 17
 * round trips.
 */
public interface IdCountProjection {

    Long getId();

    long getTotal();
}
