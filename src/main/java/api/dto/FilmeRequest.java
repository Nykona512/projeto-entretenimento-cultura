package api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Dados para cadastrar ou alterar um filme. */
public record FilmeRequest(
        @NotBlank @Size(max = 255) String titulo,
        @NotNull @Min(1) Integer duracaoMinutos) {
}
