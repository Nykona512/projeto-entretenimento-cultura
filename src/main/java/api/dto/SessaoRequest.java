package api.dto;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Componente do sistema de ingressos de cinema. */
public record SessaoRequest(@NotNull @Positive Long filmeId, @NotNull @Positive Long salaId, @NotNull LocalDateTime inicio, @NotNull
@DecimalMin("0.01") @Digits(integer = 8, fraction = 2) BigDecimal precoInteira) {
}
