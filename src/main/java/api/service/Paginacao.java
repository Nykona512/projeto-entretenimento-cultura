package api.service;

import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** Restringe a ordenação aos campos públicos e desempata pelo ID. */
final class Paginacao {
    private Paginacao() { }

    static Pageable validar(Pageable pagina, String... campos) {
        Set<String> permitidos = Set.of(campos);
        Sort sort = pagina.getSort();
        for (Sort.Order ordem : sort) {
            if (!permitidos.contains(ordem.getProperty())) {
                throw new RegraDeNegocioException("Campo de ordenação inválido: " + ordem.getProperty());
            }
        }
        if (sort.getOrderFor("id") == null) {
            sort = sort.and(Sort.by("id"));
        }
        return PageRequest.of(pagina.getPageNumber(), pagina.getPageSize(), sort);
    }
}
