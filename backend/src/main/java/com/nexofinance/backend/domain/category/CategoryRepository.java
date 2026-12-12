package com.nexofinance.backend.domain.category;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CategoryRepository extends JpaRepository<Category, Long> {

    @Query("SELECT c FROM Category c WHERE (c.user.id = :userId OR c.user IS NULL) AND c.active = true AND (:type IS NULL OR c.type = :type) ORDER BY c.name ASC")
    List<Category> findAvailableByUserIdAndType(@Param("userId") Long userId, @Param("type") CategoryType type);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Category c WHERE c.user.id = :userId AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name)) AND c.type = :type")
    boolean existsByUserIdAndNameIgnoreCaseAndType(@Param("userId") Long userId, @Param("name") String name, @Param("type") CategoryType type);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Category c WHERE c.user.id = :userId AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name)) AND c.type = :type AND c.id <> :id")
    boolean existsByUserIdAndNameIgnoreCaseAndTypeAndIdNot(@Param("userId") Long userId, @Param("name") String name, @Param("type") CategoryType type, @Param("id") Long id);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Category c WHERE c.user IS NULL AND LOWER(TRIM(c.name)) = LOWER(TRIM(:name)) AND c.type = :type")
    boolean existsByUserIsNullAndNameIgnoreCaseAndType(@Param("name") String name, @Param("type") CategoryType type);

    long countByUserIsNull();

    long countByUserId(Long userId);
}
