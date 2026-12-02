package api.controller;

import api.dto.PaginaResponse;
import api.dto.SessaoEstatisticasResponse;
import api.dto.SessaoRequest;
import api.dto.SessaoResponse;
import api.service.SessaoEstatisticasService;
import api.service.SessaoService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import java.time.LocalDateTime;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Expõe o CRUD REST de sessoes. As regras ficam no Service. */
@RestController
@RequestMapping("/sessoes")
public class SessaoController {
    private final SessaoService service;

    private final SessaoEstatisticasService estatisticas;

    public SessaoController(SessaoService service, SessaoEstatisticasService estatisticas) {
        this.service = service;
        this.estatisticas = estatisticas;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SessaoResponse criar(@Valid @RequestBody SessaoRequest dados) {
        return service.create(dados);
    }

    @GetMapping
    public PaginaResponse<SessaoResponse> listar(
            @RequestParam(required = false) Long filmeId,
            @RequestParam(required = false) Long salaId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime inicioDe,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime inicioAte,
            @ParameterObject @PageableDefault(size = 20, sort = "id") Pageable pagina) {
        return service.getAll(filmeId, salaId, inicioDe, inicioAte, pagina);
    }

    @GetMapping("/{id}")
    public SessaoResponse buscar(@PathVariable Long id) {
        return service.getOne(id);
    }

    @GetMapping("/{id}/estatisticas")
    @Operation(summary = "Consultar estatísticas assíncronas da sessão",
            description = "Retorna o último cálculo do consumer e seu estado: "
                    + "PENDENTE, DESATUALIZADA ou ATUALIZADA. Não consulta o RabbitMQ.")
    public SessaoEstatisticasResponse consultarEstatisticas(@PathVariable Long id) {
        return estatisticas.getOne(id);
    }

    @PutMapping("/{id}")
    public SessaoResponse atualizar(@PathVariable Long id, @Valid @RequestBody SessaoRequest dados) {
        return service.update(id, dados);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id) {
        service.delete(id);
    }
}
