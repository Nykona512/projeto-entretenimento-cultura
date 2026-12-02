package api.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Dados para cadastrar ou alterar uma sala. */
public record SalaRequest(
        @NotBlank @Size(max = 255) String nome,
        @NotNull @Min(1) Integer capacidade) {
}
