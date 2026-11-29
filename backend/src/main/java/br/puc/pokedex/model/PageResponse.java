package br.puc.pokedex.model;

import java.util.List;
import org.springframework.data.domain.Pageable;

/**
 * Página de resultados devolvida pela API. Um formato próprio (em vez de
 * serializar o {@code Page} do Spring) mantém o JSON estável e simples para o frontend.
 *
 * @param content       itens desta página
 * @param page          número da página (começa em 0)
 * @param size          tamanho da página pedido
 * @param totalElements total de itens que atendem aos filtros
 * @param totalPages    total de páginas
 */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <T> PageResponse<T> of(List<T> content, Pageable pageable, long totalElements) {
        int size = pageable.getPageSize();
        int totalPages = (int) ((totalElements + size - 1) / size);
        return new PageResponse<>(content, pageable.getPageNumber(), size, totalElements, totalPages);
    }
}
