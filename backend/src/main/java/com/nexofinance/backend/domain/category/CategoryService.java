package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.category.dto.CategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoryResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.GlobalCategoryModificationException;
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;

    @Transactional(readOnly = true)
    public List<CategoryResponseDTO> listCategories(Long userId, CategoryType type) {
        return categoryRepository.findAvailableByUserIdAndType(userId, type)
                .stream()
                .map(CategoryResponseDTO::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public CategoryResponseDTO findById(Long id, Long userId) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new CategoryNotFoundException(id));

        if (!category.isGlobal() && !category.getUser().getId().equals(userId)) {
            log.warn("Access denied: user {} attempted to access private category ID {} belonging to another user", userId, id);
            throw new CategoryNotFoundException(id);
        }

        return CategoryResponseDTO.fromEntity(category);
    }

    @Transactional
    public CategoryResponseDTO createCategory(CategoryRequestDTO dto, User user) {
        String normalizedName = dto.name() != null ? dto.name().trim() : "";
        if (normalizedName.isEmpty()) {
            throw new IllegalArgumentException("O nome da categoria não pode estar em branco");
        }

        if (categoryRepository.existsByUserIdAndNameIgnoreCaseAndType(user.getId(), normalizedName, dto.type())) {
            throw new CategoryAlreadyExistsException(normalizedName, dto.type().name());
        }

        Category category = Category.builder()
                .user(user)
                .name(normalizedName)
                .type(dto.type())
                .active(true)
                .build();

        Category saved = categoryRepository.save(category);
        log.info("Private category ID {} created successfully for user {}", saved.getId(), user.getId());
        return CategoryResponseDTO.fromEntity(saved);
    }

    @Transactional
    public CategoryResponseDTO updateCategory(Long id, CategoryRequestDTO dto, Long userId) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new CategoryNotFoundException(id));

        if (category.isGlobal()) {
            log.warn("Update blocked: user {} attempted to modify global category ID {}", userId, id);
            throw new GlobalCategoryModificationException("Categorias do sistema são somente-leitura e não podem ser alteradas.");
        }

        if (!category.getUser().getId().equals(userId)) {
            log.warn("Update blocked: user {} attempted to modify private category ID {} belonging to another user", userId, id);
            throw new CategoryNotFoundException(id);
        }

        String normalizedName = dto.name() != null ? dto.name().trim() : "";
        if (normalizedName.isEmpty()) {
            throw new IllegalArgumentException("O nome da categoria não pode estar em branco");
        }

        if (categoryRepository.existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(userId, normalizedName, dto.type(), id)) {
            throw new CategoryAlreadyExistsException(normalizedName, dto.type().name());
        }

        category.setName(normalizedName);
        category.setType(dto.type());

        Category updated = categoryRepository.save(category);
        log.info("Private category ID {} updated successfully by user {}", id, userId);
        return CategoryResponseDTO.fromEntity(updated);
    }

    @Transactional
    public void deactivateCategory(Long id, Long userId) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new CategoryNotFoundException(id));

        if (category.isGlobal()) {
            log.warn("Deactivation blocked: user {} attempted to deactivate global category ID {}", userId, id);
            throw new GlobalCategoryModificationException("Categorias do sistema são somente-leitura e não podem ser desativadas.");
        }

        if (!category.getUser().getId().equals(userId)) {
            log.warn("Deactivation blocked: user {} attempted to deactivate private category ID {} belonging to another user", userId, id);
            throw new CategoryNotFoundException(id);
        }

        category.setActive(false);
        categoryRepository.save(category);
        log.info("Private category ID {} logically deactivated by user {}", id, userId);
    }
}
