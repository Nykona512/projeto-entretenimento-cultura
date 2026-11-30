package api.dto;

import java.util.List;
import org.springframework.data.domain.Page;

/** Contrato JSON estável, sem expor PageImpl ou entidades JPA. */
public record PaginaResponse<T>(List<T> content, int number, int size, long totalElements,
                                int totalPages, boolean first, boolean last) {
    public static <T> PaginaResponse<T> de(Page<T> pagina) {
        return new PaginaResponse<>(pagina.getContent(), pagina.getNumber(), pagina.getSize(),
                pagina.getTotalElements(), pagina.getTotalPages(), pagina.isFirst(), pagina.isLast());
    }
}
