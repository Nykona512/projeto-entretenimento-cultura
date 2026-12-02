package api.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Dados da programação e preço de uma sessão. */
public record SessaoRequest(
        @NotNull @Positive Long filmeId,
        @NotNull @Positive Long salaId,
        @NotNull LocalDateTime inicio,
        @NotNull @DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal precoInteira) {
}
