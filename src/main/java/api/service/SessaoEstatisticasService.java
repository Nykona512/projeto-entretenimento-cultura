package api.service;

import api.dto.SessaoEstatisticasResponse;
import api.dto.SessaoEstatisticasResponse.Estado;
import api.repository.SessaoEstatisticasRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Disponibiliza a projeção assíncrona; não participa da autorização de compras. */
@Service
public class SessaoEstatisticasService {
    private final SessaoEstatisticasRepository repo;

    public SessaoEstatisticasService(SessaoEstatisticasRepository repo) {
        this.repo = repo;
    }

    @Transactional(readOnly = true)
    public SessaoEstatisticasResponse getOne(Long id) {
        var dados = repo.buscar(id).orElseThrow(() ->
                new RecursoNaoEncontradoException("Sessão não encontrada: " + id));

        if (dados.atualizadoEm() == null) {
            // Não confundir uma sessão ainda não processada com uma sessão sem vendas.
            return new SessaoEstatisticasResponse(id, Estado.PENDENTE,
                    null, null, null, null, null, null, null, null);
        }

        Estado status = dados.eventosPendentes() ? Estado.DESATUALIZADA : Estado.ATUALIZADA;
        long disponiveis = dados.capacidade().longValue() - dados.vendidos();
        BigDecimal ocupacao = BigDecimal.valueOf(dados.vendidos())
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(dados.capacidade()), 2, RoundingMode.HALF_UP);
        return new SessaoEstatisticasResponse(id, status, dados.capacidade(), dados.vendidos(),
                dados.inteiras(), dados.meias(), disponiveis, ocupacao, dados.receita(), dados.atualizadoEm());
    }
}
