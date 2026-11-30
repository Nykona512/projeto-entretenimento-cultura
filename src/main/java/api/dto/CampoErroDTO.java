package api.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** Detalhe de um campo que não passou na validação. */
@Schema(description = "Erro de validação de um campo do corpo da requisição")
public record CampoErroDTO(
        @Schema(description = "Nome do campo no JSON", example = "titulo") String campo,
        @Schema(description = "Mensagem da validação que falhou", example = "Título é obrigatório") String mensagem) {
}
