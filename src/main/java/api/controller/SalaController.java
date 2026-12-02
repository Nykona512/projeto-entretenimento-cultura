package api.controller;

import api.dto.PaginaResponse;
import api.dto.SalaRequest;
import api.dto.SalaResponse;
import api.service.SalaService;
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

/** Expõe o CRUD REST de salas. As regras ficam no Service. */
@RestController
@RequestMapping("/salas")
public class SalaController {
    private final SalaService service;

    public SalaController(SalaService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SalaResponse criar(@Valid @RequestBody SalaRequest dados) {
        return service.create(dados);
    }

    @GetMapping
    public PaginaResponse<SalaResponse> listar(
            @RequestParam(required = false) String nome,
            @RequestParam(required = false) Integer capacidade,
            @ParameterObject @PageableDefault(size = 20, sort = "id") Pageable pagina) {
        return service.getAll(nome, capacidade, pagina);
    }

    @GetMapping("/{id}")
    public SalaResponse buscar(@PathVariable Long id) {
        return service.getOne(id);
    }

    @PutMapping("/{id}")
    public SalaResponse atualizar(@PathVariable Long id, @Valid @RequestBody SalaRequest dados) {
        return service.update(id, dados);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void excluir(@PathVariable Long id) {
        service.delete(id);
    }
}
