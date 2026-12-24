package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.category.dto.CategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoryResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.GlobalCategoryModificationException;
import com.nexofinance.backend.domain.user.User;
import com.nexofinance.backend.domain.category.exception.CategoryInUseException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;
    private final SubcategoryRepository subcategoryRepository;

    /** Categorias próprias ativas. As do sistema aparecem só em {@link #listSuggestions}. */
    @Transactional(readOnly = true)
    public List<CategoryResponseDTO> listCategories(Long userId, CategoryType type) {
        return categoryRepository.findActiveOwnByUserIdAndType(userId, type)
                .stream()
                .map(CategoryResponseDTO::fromEntity)
                .toList();
    }

    /**
     * Categorias do sistema que o usuário ainda não tem. Uma sugestão some quando existe uma categoria própria
     * (ativa ou arquivada) com o mesmo nome e tipo, ignorando maiúsculas e acentos; volta se ela for excluída de vez.
     */
    @Transactional(readOnly = true)
    public List<CategoryResponseDTO> listSuggestions(Long userId, CategoryType type) {
        Set<String> owned = categoryRepository.findAllOwnByUserIdAndType(userId, type).stream()
                .map(category -> key(category.getName(), category.getType()))
                .collect(Collectors.toSet());
        return categoryRepository.findActiveGlobalByType(type).stream()
                .filter(category -> !owned.contains(key(category.getName(), category.getType())))
                .map(CategoryResponseDTO::fromEntity)
                .toList();
    }

    /**
     * Usa uma sugestão: cria a categoria própria com o mesmo nome e tipo. Se ela já existe e está ativa,
     * devolve a existente; se está arquivada, pede para restaurar.
     */
    @Transactional
    public SuggestionUse useSuggestion(Long suggestionId, User user) {
        Category suggestion = categoryRepository.findById(suggestionId)
                .filter(Category::isGlobal)
                .orElseThrow(() -> new CategoryNotFoundException(suggestionId));

        String suggestionKey = key(suggestion.getName(), suggestion.getType());
        Optional<Category> existing = categoryRepository.findAllOwnByUserIdAndType(user.getId(), suggestion.getType()).stream()
                .filter(category -> key(category.getName(), category.getType()).equals(suggestionKey))
                .findFirst();
        if (existing.isPresent()) {
            Category category = existing.get();
            if (!Boolean.TRUE.equals(category.getActive())) {
                throw new CategoryAlreadyExistsException(category.getName(), category.getType().name());
            }
            return new SuggestionUse(CategoryResponseDTO.fromEntity(category), false);
        }

        Category saved = categoryRepository.save(Category.builder()
                .user(user)
                .name(suggestion.getName())
                .type(suggestion.getType())
                .active(true)
                .build());
        log.info("Suggestion {} used by user {}: private category ID {}", suggestionId, user.getId(), saved.getId());
        return new SuggestionUse(CategoryResponseDTO.fromEntity(saved), true);
    }

    public record SuggestionUse(CategoryResponseDTO category, boolean created) {
    }

    private static String key(String name, CategoryType type) {
        String plain = Normalizer.normalize(name == null ? "" : name.trim(), Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return type + ":" + plain.toLowerCase(Locale.ROOT);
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

    @Transactional(readOnly = true)
    public List<CategoryResponseDTO> listArchivedCategories(Long userId, CategoryType type) {
        return categoryRepository.findArchivedByUserIdAndType(userId, type)
                .stream()
                .map(CategoryResponseDTO::fromEntity)
                .toList();
    }

    @Transactional
    public CategoryResponseDTO restoreCategory(Long id, Long userId) {
        Category category = findOwnedPrivateCategory(id, userId, "restauradas");
        category.setActive(true);
        Category restored = categoryRepository.saveAndFlush(category);
        log.info("Private category ID {} restored by user {}", id, userId);
        return CategoryResponseDTO.fromEntity(restored);
    }

    /**
     * Permanently deletes a private category and its subcategories, only when it was never used
     * by transactions, budgets or alerts. Otherwise the user must archive it to preserve history.
     */
    @Transactional
    public void deleteCategoryPermanently(Long id, Long userId) {
        Category category = categoryRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new CategoryNotFoundException(id));
        assertPrivateAndOwned(category, id, userId, "excluídas");

        if (categoryRepository.isReferencedByFinancialHistory(id)) {
            throw new CategoryInUseException(
                    "Esta categoria já foi usada em lançamentos ou tetos e não pode ser excluída. Arquive-a para preservar o histórico.");
        }

        try {
            subcategoryRepository.deleteAll(subcategoryRepository.findByCategory_Id(id));
            categoryRepository.delete(category);
            categoryRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new CategoryInUseException(
                    "Esta categoria passou a ser usada e não pode mais ser excluída. Arquive-a para preservar o histórico.");
        }
        log.info("Private category ID {} permanently deleted by user {}", id, userId);
    }

    /** Guarda a ordem escolhida para as categorias da pessoa (#160). */
    @Transactional
    public void reorderCategories(List<Long> ids, Long userId) {
        if (new java.util.HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("A lista tem categorias repetidas.");
        }
        java.util.Map<Long, Category> byId = new java.util.HashMap<>();
        categoryRepository.findAllById(ids).forEach(c -> byId.put(c.getId(), c));
        for (Long id : ids) {
            Category category = byId.get(id);
            if (category == null || category.isGlobal() || !category.getUser().getId().equals(userId)) {
                throw new CategoryNotFoundException(id);
            }
        }
        for (int position = 0; position < ids.size(); position++) {
            byId.get(ids.get(position)).setSortPosition(position);
        }
    }

    private Category findOwnedPrivateCategory(Long id, Long userId, String action) {
        Category category = categoryRepository.findById(id)
                .orElseThrow(() -> new CategoryNotFoundException(id));
        assertPrivateAndOwned(category, id, userId, action);
        return category;
    }

    private void assertPrivateAndOwned(Category category, Long id, Long userId, String action) {
        if (category.isGlobal()) {
            log.warn("Operation blocked: user {} attempted to modify global category ID {}", userId, id);
            throw new GlobalCategoryModificationException("Categorias do sistema são somente-leitura e não podem ser " + action + ".");
        }
        if (!category.getUser().getId().equals(userId)) {
            log.warn("Operation blocked: user {} attempted to modify private category ID {} belonging to another user", userId, id);
            throw new CategoryNotFoundException(id);
        }
    }
}
