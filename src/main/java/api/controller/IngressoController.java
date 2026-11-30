package api.controller;

import api.dto.IngressoRequest;
import api.dto.IngressoResponse;
import api.dto.ItemIngressoRequest;
import api.dto.PaginaResponse;
import api.model.TipoIngresso;
import api.service.IngressoService;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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

/** Expõe o CRUD REST de ingressos. As regras ficam no Service. */
@RestController
@RequestMapping("/ingressos")
public class IngressoController {
    private final IngressoService service;

    public IngressoController(IngressoService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public IngressoResponse criar(@Valid @RequestBody IngressoRequest dados) {
        return service.create(dados);
    }

    @GetMapping
    public PaginaResponse<IngressoResponse> listar(
            @RequestParam(required = false) Long sessaoId,
            @RequestParam(required = false) Long pedidoId,
            @RequestParam(required = false) TipoIngresso tipo,
            @ParameterObject @PageableDefault(size = 20, sort = "id") Pageable pagina) {
        return service.getAll(sessaoId, pedidoId, tipo, pagina);
    }

    @GetMapping("/{id}")
    public IngressoResponse buscar(@PathVariable Long id) {
        return service.getOne(id);
    }

    @PutMapping("/{id}")
    public IngressoResponse atualizar(@PathVariable Long id, @Valid @RequestBody ItemIngressoRequest dados) {
        return service.update(id, dados);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id) {
        service.delete(id);
    }
}
