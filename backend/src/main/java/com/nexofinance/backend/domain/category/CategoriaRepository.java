package com.nexofinance.backend.domain.category;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface CategoriaRepository extends JpaRepository<Categoria, Long> {

    @Query("SELECT c FROM Categoria c WHERE (c.usuario.id = :usuarioId OR c.usuario IS NULL) AND c.ativo = true AND (:tipo IS NULL OR c.tipo = :tipo) ORDER BY c.nome ASC")
    List<Categoria> findDisponiveisByUsuarioIdAndTipo(@Param("usuarioId") Long usuarioId, @Param("tipo") CategoriaTipo tipo);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Categoria c WHERE c.usuario.id = :usuarioId AND LOWER(TRIM(c.nome)) = LOWER(TRIM(:nome)) AND c.tipo = :tipo")
    boolean existsByUsuarioIdAndNomeIgnoreCaseAndTipo(@Param("usuarioId") Long usuarioId, @Param("nome") String nome, @Param("tipo") CategoriaTipo tipo);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Categoria c WHERE c.usuario.id = :usuarioId AND LOWER(TRIM(c.nome)) = LOWER(TRIM(:nome)) AND c.tipo = :tipo AND c.id <> :id")
    boolean existsByUsuarioIdAndNomeIgnoreCaseAndTipoAndIdNot(@Param("usuarioId") Long usuarioId, @Param("nome") String nome, @Param("tipo") CategoriaTipo tipo, @Param("id") Long id);

    @Query("SELECT CASE WHEN COUNT(c) > 0 THEN true ELSE false END FROM Categoria c WHERE c.usuario IS NULL AND LOWER(TRIM(c.nome)) = LOWER(TRIM(:nome)) AND c.tipo = :tipo")
    boolean existsByUsuarioIsNullAndNomeIgnoreCaseAndTipo(@Param("nome") String nome, @Param("tipo") CategoriaTipo tipo);

    long countByUsuarioIsNull();

    long countByUsuarioId(Long usuarioId);
}
