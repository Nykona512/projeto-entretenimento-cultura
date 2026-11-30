package api.repository;

import api.model.Sessao;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SessaoRepository extends JpaRepository<Sessao, Long>, JpaSpecificationExecutor<Sessao> {
    List<Sessao> findBySalaId(Long salaId);
    boolean existsByFilmeId(Long filmeId);
    boolean existsBySalaId(Long salaId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Sessao s where s.id = :id")
    Optional<Sessao> buscarParaVenda(@Param("id") Long id);
}
