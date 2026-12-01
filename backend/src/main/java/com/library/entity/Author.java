package com.library.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * A person who wrote one or more books.
 *
 * <p>Modelled as its own table rather than as a plain {@code author} text column
 * on {@code Book} so that the name is stored exactly once. With a text column,
 * "Robert C. Martin" and "Robert C Martin" become two different authors and
 * "list everything by this author" silently returns partial results.
 *
 * <p>Deliberately holds no {@code books} collection: nothing in the application
 * needs to walk from an author to their books yet, and an unused bidirectional
 * side is pure liability (extra queries, JSON cycles). Phase 3 can add it if a
 * genuine use case appears.
 */
@Entity
@Table(name = "authors")
public class Author {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    /** Free-text biography; TEXT rather than VARCHAR because it can be long. */
    @Column(columnDefinition = "TEXT")
    private String biography;

    protected Author() {
        // Required no-arg constructor for JPA. Not part of the public API.
    }

    public Author(String firstName, String lastName) {
        this.firstName = firstName;
        this.lastName = lastName;
    }

    /** Convenience for display and DTO mapping, e.g. "Robert C. Martin". */
    public String getFullName() {
        return firstName + " " + lastName;
    }

    public Long getId() {
        return id;
    }

    public String getFirstName() {
        return firstName;
    }

    public void setFirstName(String firstName) {
        this.firstName = firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public void setLastName(String lastName) {
        this.lastName = lastName;
    }

    public String getBiography() {
        return biography;
    }

    public void setBiography(String biography) {
        this.biography = biography;
    }
}
