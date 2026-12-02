package api.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.util.List;

/** Compra ou substituição dos ingressos de um pedido. */
public record PedidoRequest(
        @NotNull @Positive Long sessaoId,
        @NotEmpty List<@NotNull @Valid ItemIngressoRequest> ingressos) {
}
