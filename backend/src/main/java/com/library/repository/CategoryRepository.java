package com.library.repository;

import com.library.entity.Category;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/** Data access for {@link Category}. Inherited CRUD is all Phase 1 needs. */
@Repository
public interface CategoryRepository extends JpaRepository<Category, Long> {

    /** Category names are unique in the schema; check before insert for a 409. */
    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    List<Category> findAllByOrderByNameAsc();
}
