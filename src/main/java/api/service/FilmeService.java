package api.service;

import api.dto.FilmeRequest;
import api.dto.FilmeResponse;
import api.dto.PaginaResponse;
import api.mapper.FilmeMapper;
import api.model.Filme;
import api.repository.FilmeRepository;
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
public class FilmeService {
    private final FilmeRepository repo;
    private final SessaoRepository sessoes;
    private final FilmeMapper mapper;
    private final EscritaCinema escrita;

    public FilmeService(FilmeRepository repo, SessaoRepository sessoes, FilmeMapper mapper, EscritaCinema escrita) {
        this.repo = repo;
        this.sessoes = sessoes;
        this.mapper = mapper;
        this.escrita = escrita;
    }

    @Transactional
    public FilmeResponse create(FilmeRequest d) {
        escrita.bloquear();
        return mapper.paraResponse(repo.save(new Filme(d.titulo(), d.duracaoMinutos())));
    }

    @Transactional(readOnly = true)
    public PaginaResponse<FilmeResponse> getAll(String titulo, Integer duracaoMinutos, Pageable pagina) {
        Specification<Filme> filtro = (root, query, cb) -> {
            List<Predicate> condicoes = new ArrayList<>();
            if (titulo != null && !titulo.isBlank()) {
                condicoes.add(cb.gt(cb.locate(cb.lower(root.<String>get("titulo")), titulo.strip().toLowerCase(Locale.ROOT)), 0));
            }
            if (duracaoMinutos != null) {
                condicoes.add(cb.equal(root.get("duracaoMinutos"), duracaoMinutos));
            }
            return cb.and(condicoes.toArray(Predicate[]::new));
        };
        return PaginaResponse.de(repo.findAll(filtro,
                Paginacao.validar(pagina, "id", "titulo", "duracaoMinutos")).map(mapper::paraResponse));
    }

    @Transactional(readOnly = true)
    public FilmeResponse getOne(Long id) {
        return mapper.paraResponse(buscarEntidade(id));
    }

    @Transactional
    public FilmeResponse update(Long id, FilmeRequest d) {
        escrita.bloquear();
        Filme entidade = buscarEntidade(id);
        // A alteração não pode invalidar a programação ou as cotas existentes.
        if (!Objects.equals(entidade.duracaoMinutos, d.duracaoMinutos()) && sessoes.existsByFilmeId(id)) {
            throw new ConflitoException("Não é possível alterar a duração de um filme com sessões cadastradas.");
        }
        entidade.titulo = d.titulo();
        entidade.duracaoMinutos = d.duracaoMinutos();
        return mapper.paraResponse(repo.save(entidade));
    }

    @Transactional
    public void delete(Long id) {
        escrita.bloquear();
        Filme entidade = buscarEntidade(id);
        if (sessoes.existsByFilmeId(id)) {
            throw new ConflitoException("Existem sessões vinculadas a este recurso.");
        }
        repo.delete(entidade);
    }

    public Filme buscarEntidade(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Filme não encontrado: " + id));
    }
}
