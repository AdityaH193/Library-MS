package com.library.entity;

import com.library.entity.enums.RoleName;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.Objects;

/**
 * A named set of permissions: ADMIN, LIBRARIAN or MEMBER.
 *
 * <p>Kept as a table rather than a bare enum column on {@link User} so that a
 * user can hold several roles at once, and so Phase 2 can attach per-role
 * metadata (such as a permission list) without a schema redesign.
 */
@Entity
@Table(name = "roles")
public class Role {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // VARCHAR rather than MySQL's native ENUM type: Hibernate cannot match a
    // native enum against its expected metadata, so it re-issues ALTER TABLE on
    // every startup (a full table rebuild in MySQL) and would defeat
    // ddl-auto=validate in Phase 5. Adding a new constant now needs no DDL.
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true, length = 20)
    private RoleName name;

    protected Role() {
        // Required no-arg constructor for JPA.
    }

    public Role(RoleName name) {
        this.name = name;
    }

    public Long getId() {
        return id;
    }

    public RoleName getName() {
        return name;
    }

    public void setName(RoleName name) {
        this.name = name;
    }

    /*
     * equals/hashCode are defined here because Role instances live inside a
     * java.util.Set on User. Without them, two Role objects loaded in different
     * sessions but representing the same database row would be treated as
     * distinct members of the set. Based on the business key (name) rather than
     * the id, since name is immutable, unique, and present before persisting.
     */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Role role)) {
            return false;
        }
        return name == role.name;
    }

    @Override
    public int hashCode() {
        return Objects.hash(name);
    }
}
