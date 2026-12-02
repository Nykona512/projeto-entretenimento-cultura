package api.service;

import api.dto.PaginaResponse;
import api.dto.SessaoRequest;
import api.dto.SessaoResponse;
import api.mapper.SessaoMapper;
import api.mensageria.Outbox;
import api.model.Filme;
import api.model.Sala;
import api.model.Sessao;
import api.repository.IngressoRepository;
import api.repository.SessaoRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Organiza sessões, impedindo horários sobrepostos na mesma sala (R2). */
@Service
public class SessaoService {
    private final SessaoRepository repo;
    private final IngressoRepository ingressos;
    private final FilmeService filmes;
    private final SalaService salas;
    private final SessaoMapper mapper;
    private final EscritaCinema escrita;
    private final Outbox outbox;

    public SessaoService(SessaoRepository repo, IngressoRepository ingressos, FilmeService filmes,
                         SalaService salas, SessaoMapper mapper, EscritaCinema escrita, Outbox outbox) {
        this.repo = repo;
        this.ingressos = ingressos;
        this.filmes = filmes;
        this.salas = salas;
        this.mapper = mapper;
        this.escrita = escrita;
        this.outbox = outbox;
    }

    @Transactional
    public SessaoResponse create(SessaoRequest d) {
        escrita.bloquear();
        Filme filme = filmes.buscarEntidade(d.filmeId());
        Sala sala = salas.buscarEntidade(d.salaId());
        validarHorario(null, filme, sala, d.inicio());
        Sessao sessao = repo.save(new Sessao(filme, sala, d.inicio(), d.precoInteira()));
        outbox.registrar(sessao.id);
        return mapper.paraResponse(sessao);
    }

    @Transactional(readOnly = true)
    public PaginaResponse<SessaoResponse> getAll(Long filmeId, Long salaId, LocalDateTime inicioDe,
                                                 LocalDateTime inicioAte, Pageable pagina) {
        if (inicioDe != null && inicioAte != null && inicioDe.isAfter(inicioAte)) {
            throw new RegraDeNegocioException("inicioDe deve ser anterior ou igual a inicioAte.");
        }
        Specification<Sessao> filtro = (root, query, cb) -> {
            List<Predicate> condicoes = new ArrayList<>();
            if (filmeId != null) {
                condicoes.add(cb.equal(root.get("filme").get("id"), filmeId));
            }
            if (salaId != null) {
                condicoes.add(cb.equal(root.get("sala").get("id"), salaId));
            }
            if (inicioDe != null) {
                condicoes.add(cb.greaterThanOrEqualTo(root.<LocalDateTime>get("inicio"), inicioDe));
            }
            if (inicioAte != null) {
                condicoes.add(cb.lessThanOrEqualTo(root.<LocalDateTime>get("inicio"), inicioAte));
            }
            return cb.and(condicoes.toArray(Predicate[]::new));
        };
        return PaginaResponse.de(repo.findAll(filtro,
                Paginacao.validar(pagina, "id", "inicio", "precoInteira")).map(mapper::paraResponse));
    }

    @Transactional(readOnly = true)
    public SessaoResponse getOne(Long id) {
        return mapper.paraResponse(buscarEntidade(id));
    }

    @Transactional
    public SessaoResponse update(Long id, SessaoRequest d) {
        escrita.bloquear();
        Sessao sessao = buscarEntidade(id);
        boolean mudou = !Objects.equals(sessao.filme.id, d.filmeId()) || !Objects.equals(sessao.sala.id, d.salaId())
                || !sessao.inicio.equals(d.inicio()) || sessao.precoInteira.compareTo(d.precoInteira()) != 0;
        if (!mudou) {
            return mapper.paraResponse(sessao);
        }
        if (ingressos.existsBySessaoId(id)) {
            throw new ConflitoException("Não é possível alterar uma sessão com ingressos emitidos.");
        }
        Filme filme = filmes.buscarEntidade(d.filmeId());
        Sala sala = salas.buscarEntidade(d.salaId());
        validarHorario(id, filme, sala, d.inicio());
        sessao.filme = filme;
        sessao.sala = sala;
        sessao.inicio = d.inicio();
        sessao.precoInteira = d.precoInteira();
        repo.save(sessao);
        outbox.registrar(sessao.id);
        return mapper.paraResponse(sessao);
    }

    @Transactional
    public void delete(Long id) {
        escrita.bloquear();
        Sessao sessao = buscarEntidade(id);
        if (ingressos.existsBySessaoId(id)) {
            throw new ConflitoException("Existem ingressos vinculados a esta sessão.");
        }
        repo.delete(sessao);
    }

    private Sessao buscarEntidade(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Sessão não encontrada: " + id));
    }

    private void validarHorario(Long ignorarId, Filme filme, Sala sala, LocalDateTime inicio) {
        LocalDateTime novoFim = inicio.plusMinutes((long) filme.duracaoMinutos + 20);
        for (Sessao existente : repo.findBySalaId(sala.id)) {
            if (Objects.equals(existente.id, ignorarId)) {
                continue;
            }
            LocalDateTime fim = existente.inicio.plusMinutes((long) existente.filme.duracaoMinutos + 20);
            if (inicio.isBefore(fim) && existente.inicio.isBefore(novoFim)) {
                throw new RegraDeNegocioException("R2: O horário informado apresenta conflito com outra sessão nesta sala.");
            }
        }
    }
}
