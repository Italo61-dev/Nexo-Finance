package com.nexofinance.backend.domain.category;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SubcategoryRepository extends JpaRepository<Subcategory, Long> {

    @Query("SELECT s FROM Subcategory s WHERE s.category.id = :categoryId AND s.active = true AND s.category.active = true ORDER BY s.name ASC")
    List<Subcategory> findActiveByCategoryId(@Param("categoryId") Long categoryId);

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END FROM Subcategory s WHERE s.category.id = :categoryId AND LOWER(TRIM(s.name)) = LOWER(TRIM(:name))")
    boolean existsByCategoryIdAndNameIgnoreCase(@Param("categoryId") Long categoryId, @Param("name") String name);

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END FROM Subcategory s WHERE s.category.id = :categoryId AND LOWER(TRIM(s.name)) = LOWER(TRIM(:name)) AND s.id <> :id")
    boolean existsByCategoryIdAndNameIgnoreCaseAndIdNot(@Param("categoryId") Long categoryId, @Param("name") String name, @Param("id") Long id);

    @Query("SELECT s FROM Subcategory s JOIN FETCH s.category c LEFT JOIN FETCH c.user WHERE s.id = :id")
    Optional<Subcategory> findByIdWithCategory(@Param("id") Long id);
}
