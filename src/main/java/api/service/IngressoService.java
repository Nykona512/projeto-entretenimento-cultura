package api.service;

import api.dto.IngressoRequest;
import api.dto.IngressoResponse;
import api.dto.ItemIngressoRequest;
import api.dto.PaginaResponse;
import api.mapper.IngressoMapper;
import api.mensageria.Outbox;
import api.model.Ingresso;
import api.model.Pedido;
import api.model.Sessao;
import api.model.TipoIngresso;
import api.repository.IngressoRepository;
import api.repository.PedidoRepository;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Emite e altera ingressos sem permitir que o cliente informe o preço. */
@Service
public class IngressoService {
    private final IngressoRepository repo;
    private final PedidoRepository pedidos;
    private final IngressoMapper mapper;
    private final EscritaCinema escrita;
    private final Outbox outbox;

    public IngressoService(IngressoRepository repo, PedidoRepository pedidos, IngressoMapper mapper,
                           EscritaCinema escrita, Outbox outbox) {
        this.repo = repo;
        this.pedidos = pedidos;
        this.mapper = mapper;
        this.escrita = escrita;
        this.outbox = outbox;
    }

    @Transactional
    public IngressoResponse create(IngressoRequest dados) {
        escrita.bloquear();
        Pedido pedido = pedidos.findById(dados.pedidoId()).orElseThrow(() ->
                new RecursoNaoEncontradoException("Pedido não encontrado: " + dados.pedidoId()));
        List<Ingresso> existentes = repo.findByPedidoIdOrderByIdAsc(pedido.id);
        if (existentes.isEmpty()) {
            throw new ConflitoException("Pedido sem ingressos: não é possível determinar a sessão.");
        }
        validarQuantidade(existentes.size() + 1);
        Ingresso novo = emitir(existentes.getFirst().sessao, pedido, dados.tipo());
        recalcularTotal(pedido);
        outbox.registrar(novo.sessao.id);
        return mapper.paraResponse(novo);
    }

    // Usado também pelo PedidoService. A transação e o lock já estão ativos.
    Ingresso emitir(Sessao sessao, Pedido pedido, TipoIngresso tipo) {
        validarSessaoAberta(sessao);
        if (repo.countBySessaoId(sessao.id) >= sessao.sala.capacidade) {
            throw new RegraDeNegocioException("Não há mais ingressos disponíveis para esta sessão.");
        }
        if (tipo == TipoIngresso.MEIA) {
            validarCotaMeia(sessao);
        }
        return repo.saveAndFlush(new Ingresso(sessao, pedido, tipo, calcularValor(sessao, tipo)));
    }

    @Transactional(readOnly = true)
    public PaginaResponse<IngressoResponse> getAll(Long sessaoId, Long pedidoId, TipoIngresso tipo, Pageable pagina) {
        Specification<Ingresso> filtro = (root, query, cb) -> {
            List<Predicate> condicoes = new ArrayList<>();
            if (sessaoId != null) {
                condicoes.add(cb.equal(root.get("sessao").get("id"), sessaoId));
            }
            if (pedidoId != null) {
                condicoes.add(cb.equal(root.get("pedido").get("id"), pedidoId));
            }
            if (tipo != null) {
                condicoes.add(cb.equal(root.get("tipo"), tipo));
            }
            return cb.and(condicoes.toArray(Predicate[]::new));
        };
        return PaginaResponse.de(repo.findAll(filtro,
                Paginacao.validar(pagina, "id", "tipo", "valor")).map(mapper::paraResponse));
    }

    @Transactional(readOnly = true)
    public IngressoResponse getOne(Long id) {
        return mapper.paraResponse(buscarEntidade(id));
    }

    @Transactional
    public IngressoResponse update(Long id, ItemIngressoRequest dados) {
        escrita.bloquear();
        Ingresso ingresso = buscarEntidade(id);
        validarSessaoAberta(ingresso.sessao);
        if (ingresso.tipo == dados.tipo()) {
            return mapper.paraResponse(ingresso);
        }
        // Só a conversão de inteira para meia consome uma nova vaga na cota R1.
        if (dados.tipo() == TipoIngresso.MEIA) {
            validarCotaMeia(ingresso.sessao);
        }
        ingresso.tipo = dados.tipo();
        ingresso.valor = calcularValor(ingresso.sessao, dados.tipo());
        repo.saveAndFlush(ingresso);
        recalcularTotal(ingresso.pedido);
        outbox.registrar(ingresso.sessao.id);
        return mapper.paraResponse(ingresso);
    }

    @Transactional
    public void delete(Long id) {
        escrita.bloquear();
        Ingresso ingresso = buscarEntidade(id);
        validarSessaoAberta(ingresso.sessao);
        Pedido pedido = ingresso.pedido;
        if (repo.findByPedidoIdOrderByIdAsc(pedido.id).size() == 1) {
            throw new ConflitoException("O pedido deve conter pelo menos um ingresso. Para cancelar o último, exclua o pedido.");
        }
        long sessaoId = ingresso.sessao.id;
        repo.delete(ingresso);
        repo.flush();
        recalcularTotal(pedido);
        outbox.registrar(sessaoId);
    }

    private Ingresso buscarEntidade(Long id) {
        return repo.findById(id)
                .orElseThrow(() -> new RecursoNaoEncontradoException("Ingresso não encontrado: " + id));
    }

    private void validarCotaMeia(Sessao sessao) {
        long cota = sessao.sala.capacidade.longValue() * 40 / 100;
        if (repo.countBySessaoIdAndTipo(sessao.id, TipoIngresso.MEIA) >= cota) {
            throw new RegraDeNegocioException("R1: A cota de meia-entrada desta sessão (40%) já foi atingida.");
        }
    }

    private BigDecimal calcularValor(Sessao sessao, TipoIngresso tipo) {
        BigDecimal valor = tipo == TipoIngresso.MEIA
                ? sessao.precoInteira.multiply(new BigDecimal("0.50")) : sessao.precoInteira;
        return valor.setScale(2, RoundingMode.HALF_UP);
    }

    static void validarQuantidade(int quantidade) {
        if (quantidade < 1) {
            throw new RegraDeNegocioException("O pedido deve conter pelo menos um ingresso.");
        }
        if (quantidade > 6) {
            throw new RegraDeNegocioException("R3: O limite máximo permitido é de 6 ingressos por pedido.");
        }
    }

    static void validarSessaoAberta(Sessao sessao) {
        if (!sessao.inicio.isAfter(LocalDateTime.now())) {
            throw new RegraDeNegocioException("A sessão já começou.");
        }
    }

    void recalcularTotal(Pedido pedido) {
        BigDecimal total = repo.findByPedidoIdOrderByIdAsc(pedido.id).stream()
                .map(i -> i.valor).reduce(BigDecimal.ZERO, BigDecimal::add);
        // NUMERIC(10,2) no PostgreSQL: falha de domínio, não erro 500.
        if (total.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new RegraDeNegocioException("O valor total do pedido excede o limite permitido.");
        }
        pedido.valorTotal = total;
        pedidos.save(pedido);
    }
}
