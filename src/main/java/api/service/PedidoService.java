package api.service;

import api.dto.IngressoResponse;
import api.dto.ItemIngressoRequest;
import api.dto.PaginaResponse;
import api.dto.PedidoRequest;
import api.dto.PedidoResponse;
import api.mapper.IngressoMapper;
import api.mapper.PedidoMapper;
import api.mensageria.Outbox;
import api.model.Ingresso;
import api.model.Pedido;
import api.model.Sessao;
import api.repository.IngressoRepository;
import api.repository.PedidoRepository;
import api.repository.SessaoRepository;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Registra compras de até seis ingressos (R3), sempre em uma única sessão. */
@Service
public class PedidoService {
    private final PedidoRepository pedidos;
    private final SessaoRepository sessoes;
    private final IngressoRepository ingressos;
    private final IngressoService ingressoService;
    private final IngressoMapper ingressoMapper;
    private final PedidoMapper pedidoMapper;
    private final EscritaCinema escrita;
    private final Outbox outbox;

    public PedidoService(PedidoRepository pedidos, SessaoRepository sessoes, IngressoRepository ingressos,
                         IngressoService ingressoService, IngressoMapper ingressoMapper, PedidoMapper pedidoMapper,
                         EscritaCinema escrita, Outbox outbox) {
        this.pedidos = pedidos;
        this.sessoes = sessoes;
        this.ingressos = ingressos;
        this.ingressoService = ingressoService;
        this.ingressoMapper = ingressoMapper;
        this.pedidoMapper = pedidoMapper;
        this.escrita = escrita;
        this.outbox = outbox;
    }

    @Transactional
    public PedidoResponse create(PedidoRequest dados) {
        escrita.bloquear();
        IngressoService.validarQuantidade(dados.ingressos().size());
        Sessao sessao = buscarSessaoAberta(dados.sessaoId());
        Pedido pedido = pedidos.save(new Pedido(LocalDateTime.now(), BigDecimal.ZERO));
        PedidoResponse resposta = preencherPedido(pedido, sessao, dados);
        outbox.registrar(sessao.id);
        return resposta;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PedidoResponse getOne(Long id) {
        return resposta(buscarEntidade(id));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PaginaResponse<PedidoResponse> getAll(Long sessaoId, LocalDateTime dataDe, LocalDateTime dataAte,
                                                Pageable pagina) {
        if (dataDe != null && dataAte != null && dataDe.isAfter(dataAte)) {
            throw new RegraDeNegocioException("dataDe deve ser anterior ou igual a dataAte.");
        }
        Specification<Pedido> filtro = (root, query, cb) -> {
            List<Predicate> condicoes = new ArrayList<>();
            if (sessaoId != null) {
                // EXISTS evita duplicar um pedido que possui vários ingressos da sessão.
                Subquery<Long> sub = query.subquery(Long.class);
                Root<Ingresso> i = sub.from(Ingresso.class);
                sub.select(i.<Long>get("id")).where(cb.equal(i.get("pedido").get("id"), root.get("id")),
                        cb.equal(i.get("sessao").get("id"), sessaoId));
                condicoes.add(cb.exists(sub));
            }
            if (dataDe != null) {
                condicoes.add(cb.greaterThanOrEqualTo(root.<LocalDateTime>get("dataHora"), dataDe));
            }
            if (dataAte != null) {
                condicoes.add(cb.lessThanOrEqualTo(root.<LocalDateTime>get("dataHora"), dataAte));
            }
            return cb.and(condicoes.toArray(Predicate[]::new));
        };
        Page<Pedido> resultado = pedidos.findAll(filtro, Paginacao.validar(pagina, "id", "dataHora", "valorTotal"));
        List<Long> ids = resultado.getContent().stream().map(p -> p.id).toList();
        // Uma consulta para os ingressos da página, em vez de uma por pedido.
        Map<Long, List<IngressoResponse>> porPedido = ids.isEmpty() ? Map.of() :
                ingressos.findByPedidoIdInOrderByIdAsc(ids).stream().collect(Collectors.groupingBy(
                        i -> i.pedido.id, Collectors.mapping(ingressoMapper::paraResponse, Collectors.toList())));
        return PaginaResponse.de(resultado.map(p -> pedidoMapper.paraResponse(p, porPedido.getOrDefault(p.id, List.of()))));
    }

    @Transactional
    public PedidoResponse update(Long id, PedidoRequest dados) {
        escrita.bloquear();
        Pedido pedido = buscarEntidade(id);
        IngressoService.validarQuantidade(dados.ingressos().size());
        List<Ingresso> antigos = ingressos.findByPedidoIdOrderByIdAsc(id);
        antigos.forEach(i -> IngressoService.validarSessaoAberta(i.sessao));
        Sessao novaSessao = buscarSessaoAberta(dados.sessaoId());
        List<Long> sessoesAntigas = antigos.stream().map(i -> i.sessao.id).distinct().toList();
        // Libera as vagas anteriores na mesma transação. Se a nova compra falhar,
        // o rollback restaura todos os ingressos originais e o total do pedido.
        ingressos.deleteAll(antigos);
        ingressos.flush();
        PedidoResponse resposta = preencherPedido(pedido, novaSessao, dados);
        // Atualiza a sessão de origem e a de destino, sem eventos duplicados na mesma sessão.
        sessoesAntigas.stream()
                .filter(sessaoId -> !sessaoId.equals(novaSessao.id)).forEach(outbox::registrar);
        outbox.registrar(novaSessao.id);
        return resposta;
    }

    @Transactional
    public void delete(Long id) {
        escrita.bloquear();
        Pedido pedido = buscarEntidade(id);
        List<Ingresso> itens = ingressos.findByPedidoIdOrderByIdAsc(id);
        itens.forEach(i -> IngressoService.validarSessaoAberta(i.sessao));
        List<Long> sessoesAfetadas = itens.stream().map(i -> i.sessao.id).distinct().toList();
        ingressos.deleteAll(itens);
        ingressos.flush();
        pedidos.delete(pedido);
        sessoesAfetadas.forEach(outbox::registrar);
    }

    private PedidoResponse preencherPedido(Pedido pedido, Sessao sessao, PedidoRequest dados) {
        for (ItemIngressoRequest item : dados.ingressos()) {
            ingressoService.emitir(sessao, pedido, item.tipo());
        }
        ingressoService.recalcularTotal(pedido);
        return resposta(pedido);
    }

    private PedidoResponse resposta(Pedido pedido) {
        return pedidoMapper.paraResponse(pedido, ingressos.findByPedidoIdOrderByIdAsc(pedido.id).stream()
                .map(ingressoMapper::paraResponse).toList());
    }

    private Pedido buscarEntidade(Long id) {
        return pedidos.findById(id).orElseThrow(() -> new RecursoNaoEncontradoException("Pedido não encontrado: " + id));
    }

    private Sessao buscarSessaoAberta(Long id) {
        Sessao sessao = sessoes.buscarParaVenda(id).orElseThrow(() -> new RecursoNaoEncontradoException("Sessão não encontrada: " + id));
        IngressoService.validarSessaoAberta(sessao);
        return sessao;
    }
}
