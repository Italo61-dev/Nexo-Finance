package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.category.dto.SubcategoryRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoryResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.GlobalCategoryModificationException;
import com.nexofinance.backend.domain.category.exception.SubcategoryAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.SubcategoryNotFoundException;
import com.nexofinance.backend.domain.category.exception.CategoryInUseException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SubcategoryService {

    private final SubcategoryRepository subcategoryRepository;
    private final CategoryRepository categoryRepository;

    @Transactional(readOnly = true)
    public List<SubcategoryResponseDTO> listSubcategories(Long categoryId, Long userId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        if (!category.isGlobal() && !category.getUser().getId().equals(userId)) {
            log.warn("Access denied: user {} attempted to list subcategories of another user's private category ID {}", userId, categoryId);
            throw new CategoryNotFoundException(categoryId);
        }

        if (!Boolean.TRUE.equals(category.getActive())) {
            return Collections.emptyList();
        }

        return subcategoryRepository.findActiveByCategoryId(categoryId)
                .stream()
                .map(SubcategoryResponseDTO::fromEntity)
                .toList();
    }

    /** Guarda a ordem escolhida para as subcategorias de uma categoria (#160). */
    @Transactional
    public void reorderSubcategories(Long categoryId, List<Long> ids, Long userId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));
        if (category.isGlobal() || !category.getUser().getId().equals(userId)) {
            throw new CategoryNotFoundException(categoryId);
        }
        if (new java.util.HashSet<>(ids).size() != ids.size()) {
            throw new IllegalArgumentException("A lista tem subcategorias repetidas.");
        }
        java.util.Map<Long, Subcategory> byId = new java.util.HashMap<>();
        subcategoryRepository.findAllById(ids).forEach(s -> byId.put(s.getId(), s));
        for (Long id : ids) {
            Subcategory subcategory = byId.get(id);
            if (subcategory == null || !subcategory.getCategory().getUser().getId().equals(userId)) {
                throw new SubcategoryNotFoundException(id);
            }
            if (!subcategory.getCategory().getId().equals(categoryId)) {
                throw new IllegalArgumentException("Só dá para reordenar subcategorias da mesma categoria.");
            }
        }
        for (int position = 0; position < ids.size(); position++) {
            byId.get(ids.get(position)).setSortPosition(position);
        }
    }

    @Transactional
    public SubcategoryResponseDTO createSubcategory(Long categoryId, SubcategoryRequestDTO dto, Long userId) {
        Category category = categoryRepository.findById(categoryId)
                .orElseThrow(() -> new CategoryNotFoundException(categoryId));

        if (category.isGlobal()) {
            log.warn("Subcategory creation blocked: user {} attempted to create subcategory under global category ID {}", userId, categoryId);
            throw new GlobalCategoryModificationException("Não é permitido criar subcategorias em categorias do sistema.");
        }

        if (!category.getUser().getId().equals(userId)) {
            log.warn("Subcategory creation blocked: user {} attempted to create subcategory under another user's category ID {}", userId, categoryId);
            throw new CategoryNotFoundException(categoryId);
        }

        if (!Boolean.TRUE.equals(category.getActive())) {
            log.warn("Subcategory creation blocked: category ID {} is deactivated", categoryId);
            throw new IllegalArgumentException("Não é permitido adicionar subcategorias a uma categoria desativada.");
        }

        String normalizedName = dto.name() != null ? dto.name().trim() : "";
        if (normalizedName.isEmpty()) {
            throw new IllegalArgumentException("O nome da subcategoria não pode estar em branco");
        }

        if (subcategoryRepository.existsByCategoryIdAndNameIgnoreCase(categoryId, normalizedName)) {
            throw new SubcategoryAlreadyExistsException(normalizedName);
        }

        Subcategory subcategory = Subcategory.builder()
                .category(category)
                .name(normalizedName)
                .active(true)
                .build();

        Subcategory saved = subcategoryRepository.save(subcategory);
        log.info("Subcategory ID {} created successfully under category ID {} by user {}", saved.getId(), categoryId, userId);
        return SubcategoryResponseDTO.fromEntity(saved);
    }

    @Transactional
    public SubcategoryResponseDTO updateSubcategory(Long id, SubcategoryRequestDTO dto, Long userId) {
        Subcategory subcategory = subcategoryRepository.findByIdWithCategory(id)
                .orElseThrow(() -> new SubcategoryNotFoundException(id));

        Category category = subcategory.getCategory();

        if (category.isGlobal()) {
            log.warn("Subcategory update blocked: attempt to modify subcategory ID {} belonging to a global category", id);
            throw new GlobalCategoryModificationException("Não é permitido alterar subcategorias de categorias do sistema.");
        }

        if (!category.getUser().getId().equals(userId)) {
            log.warn("Subcategory update blocked: user {} attempted to modify another user's subcategory ID {}", userId, id);
            throw new SubcategoryNotFoundException(id);
        }

        String normalizedName = dto.name() != null ? dto.name().trim() : "";
        if (normalizedName.isEmpty()) {
            throw new IllegalArgumentException("O nome da subcategoria não pode estar em branco");
        }

        if (subcategoryRepository.existsByCategoryIdAndNameIgnoreCaseAndIdNot(category.getId(), normalizedName, id)) {
            throw new SubcategoryAlreadyExistsException(normalizedName);
        }

        subcategory.setName(normalizedName);
        Subcategory updated = subcategoryRepository.save(subcategory);
        log.info("Subcategory ID {} updated successfully by user {}", id, userId);
        return SubcategoryResponseDTO.fromEntity(updated);
    }

    @Transactional
    public void deactivateSubcategory(Long id, Long userId) {
        Subcategory subcategory = subcategoryRepository.findByIdWithCategory(id)
                .orElseThrow(() -> new SubcategoryNotFoundException(id));

        Category category = subcategory.getCategory();

        if (category.isGlobal()) {
            log.warn("Subcategory deactivation blocked: attempt to deactivate subcategory ID {} belonging to a global category", id);
            throw new GlobalCategoryModificationException("Não é permitido desativar subcategorias de categorias do sistema.");
        }

        if (!category.getUser().getId().equals(userId)) {
            log.warn("Subcategory deactivation blocked: user {} attempted to deactivate another user's subcategory ID {}", userId, id);
            throw new SubcategoryNotFoundException(id);
        }

        subcategory.setActive(false);
        subcategoryRepository.save(subcategory);
        log.info("Subcategory ID {} logically deactivated by user {}", id, userId);
    }

    @Transactional(readOnly = true)
    public List<SubcategoryResponseDTO> listArchivedSubcategories(Long userId) {
        return subcategoryRepository.findArchivedByUserId(userId)
                .stream()
                .map(SubcategoryResponseDTO::fromEntity)
                .toList();
    }

    @Transactional
    public SubcategoryResponseDTO restoreSubcategory(Long id, Long userId) {
        Subcategory subcategory = findOwnedSubcategory(id, userId, "restauradas");
        if (!Boolean.TRUE.equals(subcategory.getCategory().getActive())) {
            throw new IllegalArgumentException("Restaure a categoria antes de restaurar esta subcategoria.");
        }
        subcategory.setActive(true);
        Subcategory restored = subcategoryRepository.saveAndFlush(subcategory);
        log.info("Subcategory ID {} restored by user {}", id, userId);
        return SubcategoryResponseDTO.fromEntity(restored);
    }

    /**
     * Permanently deletes a subcategory only when no transaction references it.
     */
    @Transactional
    public void deleteSubcategoryPermanently(Long id, Long userId) {
        Subcategory subcategory = findOwnedSubcategory(id, userId, "excluídas");
        if (subcategoryRepository.isReferencedByTransactions(id)) {
            throw new CategoryInUseException(
                    "Esta subcategoria já foi usada em lançamentos e não pode ser excluída. Arquive-a para preservar o histórico.");
        }
        try {
            subcategoryRepository.delete(subcategory);
            subcategoryRepository.flush();
        } catch (DataIntegrityViolationException exception) {
            throw new CategoryInUseException(
                    "Esta subcategoria passou a ser usada e não pode mais ser excluída. Arquive-a para preservar o histórico.");
        }
        log.info("Subcategory ID {} permanently deleted by user {}", id, userId);
    }

    private Subcategory findOwnedSubcategory(Long id, Long userId, String action) {
        Subcategory subcategory = subcategoryRepository.findByIdWithCategory(id)
                .orElseThrow(() -> new SubcategoryNotFoundException(id));
        Category category = subcategory.getCategory();
        if (category.isGlobal()) {
            throw new GlobalCategoryModificationException("Subcategorias de categorias do sistema não podem ser " + action + ".");
        }
        if (!category.getUser().getId().equals(userId)) {
            log.warn("Operation blocked: user {} attempted to modify another user's subcategory ID {}", userId, id);
            throw new SubcategoryNotFoundException(id);
        }
        return subcategory;
    }
}
