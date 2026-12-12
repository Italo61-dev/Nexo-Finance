package com.nexofinance.backend.domain.category;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SubcategoriaRepository extends JpaRepository<Subcategoria, Long> {

    @Query("SELECT s FROM Subcategoria s WHERE s.categoria.id = :categoriaId AND s.ativo = true AND s.categoria.ativo = true ORDER BY s.nome ASC")
    List<Subcategoria> findAtivasByCategoriaId(@Param("categoriaId") Long categoriaId);

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END FROM Subcategoria s WHERE s.categoria.id = :categoriaId AND LOWER(TRIM(s.nome)) = LOWER(TRIM(:nome))")
    boolean existsByCategoriaIdAndNomeIgnoreCase(@Param("categoriaId") Long categoriaId, @Param("nome") String nome);

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END FROM Subcategoria s WHERE s.categoria.id = :categoriaId AND LOWER(TRIM(s.nome)) = LOWER(TRIM(:nome)) AND s.id <> :id")
    boolean existsByCategoriaIdAndNomeIgnoreCaseAndIdNot(@Param("categoriaId") Long categoriaId, @Param("nome") String nome, @Param("id") Long id);

    @Query("SELECT s FROM Subcategoria s JOIN FETCH s.categoria c LEFT JOIN FETCH c.usuario WHERE s.id = :id")
    Optional<Subcategoria> findByIdWithCategoria(@Param("id") Long id);
}
