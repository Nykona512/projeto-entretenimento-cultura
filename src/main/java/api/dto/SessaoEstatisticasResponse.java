package api.dto;

import java.math.BigDecimal;
import java.time.Instant;

/** Última projeção calculada pelo consumer. Campos numéricos nulos antes do primeiro cálculo. */
public record SessaoEstatisticasResponse(
        Long sessaoId,
        Estado status,
        Integer capacidade,
        Long ingressosVendidos,
        Long ingressosInteira,
        Long ingressosMeia,
        Long ingressosDisponiveis,
        BigDecimal percentualOcupacao,
        BigDecimal receitaTotal,
        Instant atualizadoEm) {

    public enum Estado {
        PENDENTE,
        DESATUALIZADA,
        ATUALIZADA
    }
}
