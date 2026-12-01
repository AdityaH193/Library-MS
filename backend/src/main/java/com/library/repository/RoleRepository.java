package com.library.repository;

import com.library.entity.Role;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.library.entity.enums.RoleName;

import java.util.Optional;

/** Data access for {@link Role}. */
@Repository
public interface RoleRepository extends JpaRepository<Role, Long> {

    /** Resolves the Role row to attach to a user at registration. */
    Optional<Role> findByName(RoleName name);
}
