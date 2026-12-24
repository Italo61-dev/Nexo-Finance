package com.nexofinance.backend.domain.category;

import org.springframework.data.jpa.repository.JpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    /** Categorias próprias ativas do usuário. As do sistema são só sugestões (#108). */
    @Query("SELECT c FROM Category c WHERE c.user.id = :userId AND c.active = true AND (:type IS NULL OR c.type = :type) ORDER BY CASE WHEN c.sortPosition IS NULL THEN 1 ELSE 0 END, c.sortPosition ASC, c.name ASC")
    List<Category> findActiveOwnByUserIdAndType(@Param("userId") Long userId, @Param("type") CategoryType type);

    /** Todas as categorias próprias (ativas e arquivadas), usadas para esconder sugestões já usadas. */
    @Query("SELECT c FROM Category c WHERE c.user.id = :userId AND (:type IS NULL OR c.type = :type)")
    List<Category> findAllOwnByUserIdAndType(@Param("userId") Long userId, @Param("type") CategoryType type);

    @Query("SELECT c FROM Category c WHERE c.user IS NULL AND c.active = true AND (:type IS NULL OR c.type = :type) ORDER BY c.name ASC")
    List<Category> findActiveGlobalByType(@Param("type") CategoryType type);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Category c WHERE c.user.id = :userId AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name)) AND c.type = :type")
    boolean existsByUserIdAndNameIgnoreCaseAndType(@Param("userId") Long userId, @Param("name") String name, @Param("type") CategoryType type);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Category c WHERE c.user.id = :userId AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name)) AND c.type = :type AND c.id <> :id")
    boolean existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(@Param("userId") Long userId, @Param("name") String name, @Param("type") CategoryType type, @Param("id") Long id);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Category c WHERE c.user IS NULL AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name)) AND c.type = :type")
    boolean existsByUserIsNullAndNameIgnoreCaseAndType(@Param("name") String name, @Param("type") CategoryType type);

    @Query("SELECT c FROM Category c WHERE c.user.id = :userId AND c.active = false AND (:type IS NULL OR c.type = :type) ORDER BY c.name ASC")
    List<Category> findArchivedByUserIdAndType(@Param("userId") Long userId, @Param("type") CategoryType type);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Category c LEFT JOIN FETCH c.user WHERE c.id = :id")
    Optional<Category> findByIdForUpdate(@Param("id") Long id);

    /**
     * True when the category is referenced by financial history (transactions always carry their category).
     */
    @Query(value = """
            SELECT EXISTS (SELECT 1 FROM transactions t WHERE t.category_id = :categoryId)
                OR EXISTS (SELECT 1 FROM category_budgets b WHERE b.category_id = :categoryId)
                OR EXISTS (SELECT 1 FROM category_alerts a WHERE a.category_id = :categoryId)
            """, nativeQuery = true)
    boolean isReferencedByFinancialHistory(@Param("categoryId") Long categoryId);

    long countByUserIsNull();

    long countByUserId(Long userId);
}
