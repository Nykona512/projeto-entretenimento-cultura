package api.service;

import api.dto.PaginaResponse;
import api.dto.SalaRequest;
import api.dto.SalaResponse;
import api.mapper.SalaMapper;
import api.model.Sala;
import api.repository.SalaRepository;
import api.repository.SessaoRepository;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SalaService {
    private final SalaRepository repo;
    private final SessaoRepository sessoes;
    private final SalaMapper mapper;
    private final EscritaCinema escrita;

    public SalaService(SalaRepository repo, SessaoRepository sessoes, SalaMapper mapper, EscritaCinema escrita) {
        this.repo = repo;
        this.sessoes = sessoes;
        this.mapper = mapper;
        this.escrita = escrita;
    }

    @Transactional
    public SalaResponse create(SalaRequest d) {
        escrita.bloquear();
        return mapper.paraResponse(repo.save(new Sala(d.nome(), d.capacidade())));
    }

    @Transactional(readOnly = true)
    public PaginaResponse<SalaResponse> getAll(String nome, Integer capacidade, Pageable pagina) {
        Specification<Sala> filtro = (root, query, cb) -> {
            List<Predicate> condicoes = new ArrayList<>();
            if (nome != null && !nome.isBlank()) {
                condicoes.add(cb.gt(cb.locate(cb.lower(root.<String>get("nome")), nome.strip().toLowerCase(Locale.ROOT)), 0));
            }
            if (capacidade != null) {
                condicoes.add(cb.equal(root.get("capacidade"), capacidade));
            }
            return cb.and(condicoes.toArray(Predicate[]::new));
        };
        return PaginaResponse.de(repo.findAll(filtro,
                Paginacao.validar(pagina, "id", "nome", "capacidade")).map(mapper::paraResponse));
    }

    @Transactional(readOnly = true)
    public SalaResponse getOne(Long id) {
        return mapper.paraResponse(buscarEntidade(id));
    }

    @Transactional
    public SalaResponse update(Long id, SalaRequest d) {
        escrita.bloquear();
        Sala entidade = buscarEntidade(id);
        // A alteração não pode invalidar a programação ou as cotas existentes.
        if (!Objects.equals(entidade.capacidade, d.capacidade()) && sessoes.existsBySalaId(id)) {
            throw new ConflitoException("Não é possível alterar a capacidade de uma sala com sessões cadastradas.");
        }
        entidade.nome = d.nome();
        entidade.capacidade = d.capacidade();
        return mapper.paraResponse(repo.save(entidade));
    }

    @Transactional
    public void delete(Long id) {
        escrita.bloquear();
        Sala entidade = buscarEntidade(id);
        if (sessoes.existsBySalaId(id)) {
            throw new ConflitoException("Existem sessões vinculadas a este recurso.");
        }
        repo.delete(entidade);
    }

    public Sala buscarEntidade(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Sala não encontrada: " + id));
    }
}
