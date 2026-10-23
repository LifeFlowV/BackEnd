package br.com.lifeflow.common.web;

import java.util.List;
import java.util.function.Function;
import org.springframework.data.domain.Page;

/** Formato estável de página para a API (evita serializar PageImpl diretamente). */
public record PageResponse<T>(List<T> content, long totalElements, int totalPages, int page, int size) {
    public static <E, T> PageResponse<T> of(Page<E> page, Function<E, T> mapper) {
        return new PageResponse<>(page.getContent().stream().map(mapper).toList(), page.getTotalElements(),
                page.getTotalPages(), page.getNumber(), page.getSize());
    }
}
