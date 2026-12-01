package com.library.service;

import com.library.dto.CategoryRequest;
import com.library.dto.CategoryResponse;
import com.library.entity.Category;
import com.library.exception.BusinessRuleException;
import com.library.exception.DuplicateResourceException;
import com.library.exception.ResourceNotFoundException;
import com.library.recommendation.CatalogChangedEvent;
import com.library.repository.BookRepository;
import com.library.repository.CategoryRepository;
import com.library.repository.IdCountProjection;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Categories as first-class catalogue records.
 *
 * <p>Same gap as authors: {@code BookRequest} requires a {@code categoryId}
 * and no endpoint could produce one. The React client compensated by
 * downloading the entire catalogue and deriving the category list from it -
 * this gives it a real source with accurate counts.
 */
@Service
@Transactional(readOnly = true)
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final BookRepository bookRepository;
    private final ApplicationEventPublisher eventPublisher;

    public CategoryService(CategoryRepository categoryRepository,
                           BookRepository bookRepository,
                           ApplicationEventPublisher eventPublisher) {
        this.categoryRepository = categoryRepository;
        this.bookRepository = bookRepository;
        this.eventPublisher = eventPublisher;
    }

    /** Every category, alphabetical, each with its title count. */
    public List<CategoryResponse> getAll() {
        Map<Long, Long> counts = bookCounts();
        return categoryRepository.findAllByOrderByNameAsc()
                .stream()
                .map(category -> toResponse(category,
                        counts.getOrDefault(category.getId(), 0L)))
                .toList();
    }

    public CategoryResponse getById(Long id) {
        return toResponse(load(id), bookRepository.countByCategoryId(id));
    }

    @Transactional
    public CategoryResponse create(CategoryRequest request) {
        String name = request.name().trim();

        // categories.name carries a unique index. Checking first turns the
        // constraint violation into a 409 that names the offending value.
        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw new DuplicateResourceException("Category", "name", name);
        }

        Category category = new Category(name);
        category.setDescription(blankToNull(request.description()));

        Category saved = categoryRepository.save(category);
        // Category name is part of each book's TF-IDF document text.
        eventPublisher.publishEvent(
                new CatalogChangedEvent("category created: " + saved.getId()));
        return toResponse(saved, 0L);
    }

    @Transactional
    public CategoryResponse update(Long id, CategoryRequest request) {
        Category category = load(id);
        String name = request.name().trim();

        if (categoryRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new DuplicateResourceException("Category", "name", name);
        }

        category.setName(name);
        category.setDescription(blankToNull(request.description()));

        eventPublisher.publishEvent(new CatalogChangedEvent("category updated: " + id));
        return toResponse(category, bookRepository.countByCategoryId(id));
    }

    @Transactional
    public void delete(Long id) {
        Category category = load(id);

        // Book.category is a non-null foreign key; see AuthorService.delete.
        long titles = bookRepository.countByCategoryId(id);
        if (titles > 0) {
            throw new BusinessRuleException("CATEGORY_HAS_BOOKS",
                    ("'%s' has %d title(s) filed under it and cannot be deleted. "
                     + "Move those books to another category first.")
                            .formatted(category.getName(), titles));
        }

        categoryRepository.delete(category);
        eventPublisher.publishEvent(new CatalogChangedEvent("category deleted: " + id));
    }

    private Category load(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", id));
    }

    private Map<Long, Long> bookCounts() {
        Map<Long, Long> counts = new HashMap<>();
        for (IdCountProjection row : bookRepository.countBooksPerCategory()) {
            counts.put(row.getId(), row.getTotal());
        }
        return counts;
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }

    private static CategoryResponse toResponse(Category category, long bookCount) {
        return new CategoryResponse(
                category.getId(),
                category.getName(),
                category.getDescription(),
                bookCount);
    }
}
