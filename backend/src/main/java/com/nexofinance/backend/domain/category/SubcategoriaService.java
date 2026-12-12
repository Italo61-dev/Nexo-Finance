package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.category.dto.SubcategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.SubcategoriaResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoriaGlobalModificationException;
import com.nexofinance.backend.domain.category.exception.CategoriaNotFoundException;
import com.nexofinance.backend.domain.category.exception.SubcategoriaAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.SubcategoriaNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class SubcategoriaService {

    private final SubcategoriaRepository subcategoriaRepository;
    private final CategoriaRepository categoriaRepository;

    @Transactional(readOnly = true)
    public List<SubcategoriaResponseDTO> listarSubcategorias(Long categoriaId, Long usuarioId) {
        Categoria categoria = categoriaRepository.findById(categoriaId)
                .orElseThrow(() -> new CategoriaNotFoundException(categoriaId));

        if (!categoria.isGlobal() && !categoria.getUsuario().getId().equals(usuarioId)) {
            log.warn("Acesso bloqueado: usuário {} tentou listar subcategorias de categoria particular alheia ID {}", usuarioId, categoriaId);
            throw new CategoriaNotFoundException(categoriaId);
        }

        if (!Boolean.TRUE.equals(categoria.getAtivo())) {
            return Collections.emptyList();
        }

        return subcategoriaRepository.findAtivasByCategoriaId(categoriaId)
                .stream()
                .map(SubcategoriaResponseDTO::fromEntity)
                .toList();
    }

    @Transactional
    public SubcategoriaResponseDTO criarSubcategoria(Long categoriaId, SubcategoriaRequestDTO dto, Long usuarioId) {
        Categoria categoria = categoriaRepository.findById(categoriaId)
                .orElseThrow(() -> new CategoriaNotFoundException(categoriaId));

        if (categoria.isGlobal()) {
            log.warn("Criação de subcategoria bloqueada: usuário {} tentou criar subcategoria na categoria global ID {}", usuarioId, categoriaId);
            throw new CategoriaGlobalModificationException("Não é permitido criar subcategorias em categorias do sistema.");
        }

        if (!categoria.getUsuario().getId().equals(usuarioId)) {
            log.warn("Criação de subcategoria bloqueada: usuário {} tentou criar subcategoria na categoria alheia ID {}", usuarioId, categoriaId);
            throw new CategoriaNotFoundException(categoriaId);
        }

        if (!Boolean.TRUE.equals(categoria.getAtivo())) {
            log.warn("Criação de subcategoria bloqueada: categoria ID {} está desativada", categoriaId);
            throw new IllegalArgumentException("Não é permitido adicionar subcategorias a uma categoria desativada.");
        }

        String nomeFormatado = dto.nome() != null ? dto.nome().trim() : "";
        if (nomeFormatado.isEmpty()) {
            throw new IllegalArgumentException("O nome da subcategoria não pode estar em branco");
        }

        if (subcategoriaRepository.existsByCategoriaIdAndNomeIgnoreCase(categoriaId, nomeFormatado)) {
            throw new SubcategoriaAlreadyExistsException(nomeFormatado);
        }

        Subcategoria subcategoria = Subcategoria.builder()
                .categoria(categoria)
                .nome(nomeFormatado)
                .ativo(true)
                .build();

        Subcategoria salva = subcategoriaRepository.save(subcategoria);
        log.info("Subcategoria ID {} criada com sucesso na categoria ID {} pelo usuário {}", salva.getId(), categoriaId, usuarioId);
        return SubcategoriaResponseDTO.fromEntity(salva);
    }

    @Transactional
    public SubcategoriaResponseDTO atualizarSubcategoria(Long id, SubcategoriaRequestDTO dto, Long usuarioId) {
        Subcategoria subcategoria = subcategoriaRepository.findByIdWithCategoria(id)
                .orElseThrow(() -> new SubcategoriaNotFoundException(id));

        Categoria categoria = subcategoria.getCategoria();

        if (categoria.isGlobal()) {
            log.warn("Alteração de subcategoria bloqueada: tentativa de alterar subcategoria ID {} de categoria global", id);
            throw new CategoriaGlobalModificationException("Não é permitido alterar subcategorias de categorias do sistema.");
        }

        if (!categoria.getUsuario().getId().equals(usuarioId)) {
            log.warn("Alteração de subcategoria bloqueada: usuário {} tentou alterar subcategoria alheia ID {}", usuarioId, id);
            throw new SubcategoriaNotFoundException(id);
        }

        String nomeFormatado = dto.nome() != null ? dto.nome().trim() : "";
        if (nomeFormatado.isEmpty()) {
            throw new IllegalArgumentException("O nome da subcategoria não pode estar em branco");
        }

        if (subcategoriaRepository.existsByCategoriaIdAndNomeIgnoreCaseAndIdNot(categoria.getId(), nomeFormatado, id)) {
            throw new SubcategoriaAlreadyExistsException(nomeFormatado);
        }

        subcategoria.setNome(nomeFormatado);
        Subcategoria atualizada = subcategoriaRepository.save(subcategoria);
        log.info("Subcategoria ID {} atualizada com sucesso pelo usuário {}", id, usuarioId);
        return SubcategoriaResponseDTO.fromEntity(atualizada);
    }

    @Transactional
    public void desativarSubcategoria(Long id, Long usuarioId) {
        Subcategoria subcategoria = subcategoriaRepository.findByIdWithCategoria(id)
                .orElseThrow(() -> new SubcategoriaNotFoundException(id));

        Categoria categoria = subcategoria.getCategoria();

        if (categoria.isGlobal()) {
            log.warn("Desativação de subcategoria bloqueada: tentativa de desativar subcategoria ID {} de categoria global", id);
            throw new CategoriaGlobalModificationException("Não é permitido desativar subcategorias de categorias do sistema.");
        }

        if (!categoria.getUsuario().getId().equals(usuarioId)) {
            log.warn("Desativação de subcategoria bloqueada: usuário {} tentou desativar subcategoria alheia ID {}", usuarioId, id);
            throw new SubcategoriaNotFoundException(id);
        }

        subcategoria.setAtivo(false);
        subcategoriaRepository.save(subcategoria);
        log.info("Subcategoria ID {} desativada logicamente pelo usuário {}", id, usuarioId);
    }
}
