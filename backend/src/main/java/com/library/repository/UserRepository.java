package com.library.repository;

import com.library.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/** Data access for {@link User}. */
@Repository
public interface UserRepository extends JpaRepository<User, Long> {

    /**
     * Loads a user for login. Email is the login identifier and carries a UNIQUE
     * constraint, so at most one row can ever match.
     */
    Optional<User> findByEmail(String email);

    /**
     * Pre-checks registration so a duplicate email returns a clean 409 rather
     * than surfacing as a database constraint violation.
     */
    boolean existsByEmail(String email);

    /** Members in a given account state, for analytics. */
    long countByStatus(com.library.entity.enums.UserStatus status);

    /**
     * How many users hold a given role.
     *
     * <p>Joins the many-to-many role association. Counts users, not join rows,
     * so a user holding both ADMIN and LIBRARIAN is counted once per role -
     * which is the correct reading of "how many librarians are there".
     */
    @org.springframework.data.jpa.repository.Query(
            "SELECT COUNT(DISTINCT u.id) FROM User u JOIN u.roles r WHERE r.name = :roleName")
    long countByRoleName(@org.springframework.data.repository.query.Param("roleName")
                         com.library.entity.enums.RoleName roleName);
}
