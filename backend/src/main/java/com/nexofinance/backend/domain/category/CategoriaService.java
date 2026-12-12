package com.nexofinance.backend.domain.category;

import com.nexofinance.backend.domain.category.dto.CategoriaRequestDTO;
import com.nexofinance.backend.domain.category.dto.CategoriaResponseDTO;
import com.nexofinance.backend.domain.category.exception.CategoriaAlreadyExistsException;
import com.nexofinance.backend.domain.category.exception.CategoriaGlobalModificationException;
import com.nexofinance.backend.domain.category.exception.CategoriaNotFoundException;
import com.nexofinance.backend.domain.user.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class CategoriaService {

    private final CategoriaRepository categoriaRepository;

    @Transactional(readOnly = true)
    public List<CategoriaResponseDTO> listarCategorias(Long usuarioId, CategoriaTipo tipo) {
        return categoriaRepository.findDisponiveisByUsuarioIdAndTipo(usuarioId, tipo)
                .stream()
                .map(CategoriaResponseDTO::fromEntity)
                .toList();
    }

    @Transactional(readOnly = true)
    public CategoriaResponseDTO buscarPorId(Long id, Long usuarioId) {
        Categoria categoria = categoriaRepository.findById(id)
                .orElseThrow(() -> new CategoriaNotFoundException(id));

        if (!categoria.isGlobal() && !categoria.getUsuario().getId().equals(usuarioId)) {
            log.warn("Acesso bloqueado: usuário {} tentou acessar categoria particular alheia ID {}", usuarioId, id);
            throw new CategoriaNotFoundException(id);
        }

        return CategoriaResponseDTO.fromEntity(categoria);
    }

    @Transactional
    public CategoriaResponseDTO criarCategoria(CategoriaRequestDTO dto, User usuario) {
        String nomeFormatado = dto.nome() != null ? dto.nome().trim() : "";
        if (nomeFormatado.isEmpty()) {
            throw new IllegalArgumentException("O nome da categoria não pode estar em branco");
        }

        if (categoriaRepository.existsByUsuarioIdAndNomeIgnoreCaseAndTipo(usuario.getId(), nomeFormatado, dto.tipo())) {
            throw new CategoriaAlreadyExistsException(nomeFormatado, dto.tipo().name());
        }

        Categoria categoria = Categoria.builder()
                .usuario(usuario)
                .nome(nomeFormatado)
                .tipo(dto.tipo())
                .ativo(true)
                .build();

        Categoria salva = categoriaRepository.save(categoria);
        log.info("Categoria particular ID {} criada com sucesso para usuário {}", salva.getId(), usuario.getId());
        return CategoriaResponseDTO.fromEntity(salva);
    }

    @Transactional
    public CategoriaResponseDTO atualizarCategoria(Long id, CategoriaRequestDTO dto, Long usuarioId) {
        Categoria categoria = categoriaRepository.findById(id)
                .orElseThrow(() -> new CategoriaNotFoundException(id));

        if (categoria.isGlobal()) {
            log.warn("Tentativa de alteração bloqueada: usuário {} tentou alterar categoria global ID {}", usuarioId, id);
            throw new CategoriaGlobalModificationException("Categorias do sistema são somente-leitura e não podem ser alteradas.");
        }

        if (!categoria.getUsuario().getId().equals(usuarioId)) {
            log.warn("Tentativa de alteração bloqueada: usuário {} tentou alterar categoria particular de outro usuário ID {}", usuarioId, id);
            throw new CategoriaNotFoundException(id);
        }

        String nomeFormatado = dto.nome() != null ? dto.nome().trim() : "";
        if (nomeFormatado.isEmpty()) {
            throw new IllegalArgumentException("O nome da categoria não pode estar em branco");
        }

        if (categoriaRepository.existsByUsuarioIdAndNomeIgnoreCaseAndTipoAndIdNot(usuarioId, nomeFormatado, dto.tipo(), id)) {
            throw new CategoriaAlreadyExistsException(nomeFormatado, dto.tipo().name());
        }

        categoria.setNome(nomeFormatado);
        categoria.setTipo(dto.tipo());

        Categoria atualizada = categoriaRepository.save(categoria);
        log.info("Categoria particular ID {} atualizada com sucesso pelo usuário {}", id, usuarioId);
        return CategoriaResponseDTO.fromEntity(atualizada);
    }

    @Transactional
    public void desativarCategoria(Long id, Long usuarioId) {
        Categoria categoria = categoriaRepository.findById(id)
                .orElseThrow(() -> new CategoriaNotFoundException(id));

        if (categoria.isGlobal()) {
            log.warn("Tentativa de desativação bloqueada: usuário {} tentou desativar categoria global ID {}", usuarioId, id);
            throw new CategoriaGlobalModificationException("Categorias do sistema são somente-leitura e não podem ser desativadas.");
        }

        if (!categoria.getUsuario().getId().equals(usuarioId)) {
            log.warn("Tentativa de desativação bloqueada: usuário {} tentou desativar categoria particular alheia ID {}", usuarioId, id);
            throw new CategoriaNotFoundException(id);
        }

        categoria.setAtivo(false);
        categoriaRepository.save(categoria);
        log.info("Categoria particular ID {} desativada logicamente pelo usuário {}", id, usuarioId);
    }
}
