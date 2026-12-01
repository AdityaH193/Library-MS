package com.library.repository;

import com.library.entity.Author;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Data access for {@link Author}. Inherited CRUD is all Phase 1 needs. */
@Repository
public interface AuthorRepository extends JpaRepository<Author, Long> {

    /**
     * Duplicate guard. Authors have no unique constraint in the schema - two
     * different people genuinely can share a name - so this is a warning-level
     * check the service turns into a 409 rather than a database rule.
     */
    boolean existsByFirstNameIgnoreCaseAndLastNameIgnoreCase(String firstName, String lastName);

    boolean existsByFirstNameIgnoreCaseAndLastNameIgnoreCaseAndIdNot(
            String firstName, String lastName, Long id);

    List<Author> findAllByOrderByLastNameAscFirstNameAsc();
}
