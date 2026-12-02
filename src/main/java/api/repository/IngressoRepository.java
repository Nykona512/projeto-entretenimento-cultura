package api.repository;

import api.model.Ingresso;
import api.model.TipoIngresso;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface IngressoRepository extends JpaRepository<Ingresso, Long>, JpaSpecificationExecutor<Ingresso> {
    long countBySessaoId(Long sessaoId);
    long countBySessaoIdAndTipo(Long sessaoId, TipoIngresso tipo);
    boolean existsBySessaoId(Long sessaoId);
    List<Ingresso> findByPedidoIdOrderByIdAsc(Long pedidoId);
    List<Ingresso> findByPedidoIdInOrderByIdAsc(Collection<Long> pedidoIds);
}
