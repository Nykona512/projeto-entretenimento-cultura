package api.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Dados públicos devolvidos nas consultas e cadastros de sessao. */
public record SessaoResponse(Long id, Long filmeId, Long salaId, LocalDateTime inicio, BigDecimal precoInteira) {
}
