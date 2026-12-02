package api.dto;

import api.model.TipoIngresso;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** Adiciona um ingresso a um pedido existente; a sessão e o preço vêm do servidor. */
public record IngressoRequest(@NotNull @Positive Long pedidoId, @NotNull TipoIngresso tipo) {
}
