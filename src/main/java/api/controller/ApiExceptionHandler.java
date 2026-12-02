package api.controller;

import api.dto.CampoErroDTO;
import api.dto.ErroDTO;
import api.service.ConflitoException;
import api.service.RecursoNaoEncontradoException;
import api.service.RegraDeNegocioException;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Converte exceções conhecidas em respostas HTTP padronizadas. */
@RestControllerAdvice
public class ApiExceptionHandler {
    // 404: trata a classe-mãe, então vale para toda exceção que herda dela --
    // a resposta é a mesma, só a mensagem muda (e já vem pronta de cada exceção).
    @ExceptionHandler(RecursoNaoEncontradoException.class)
    public ResponseEntity<ErroDTO> tratarNaoEncontrado(RecursoNaoEncontradoException e, HttpServletRequest request) {
        // Sem erros de campo: a lista vai vazia, mas vai (o campo sempre existe).
        return responder(HttpStatus.NOT_FOUND, e.getMessage(), request, List.of());
    }
    // 400 de regra de negócio: o pedido veio no formato certo, mas o Service
    // não pode aceitá-lo. A mensagem já vem pronta, explicando a regra.
    @ExceptionHandler(RegraDeNegocioException.class)
    public ResponseEntity<ErroDTO> tratarRegraDeNegocio(RegraDeNegocioException e, HttpServletRequest request) {
        // Sem erros de campo: o problema não é um campo, é a regra.
        return responder(HttpStatus.BAD_REQUEST, e.getMessage(), request, List.of());
    }
    // 400 de validação: o @Valid reprovou o DTO antes do Controller rodar.
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErroDTO> tratarValidacao(MethodArgumentNotValidException e, HttpServletRequest request) {
        // Cada FieldError vira um CampoErroDTO {campo, mensagem}.
        List<CampoErroDTO> campos = e.getBindingResult().getFieldErrors().stream()
                .map(erro -> new CampoErroDTO(erro.getField(), erro.getDefaultMessage()))
                .sorted(Comparator.comparing(CampoErroDTO::campo)
                        .thenComparing(CampoErroDTO::mensagem))
                .toList();
        // A mensagem geral é fixa; o detalhe de cada campo está na lista.
        return responder(HttpStatus.BAD_REQUEST, "Dados inválidos: confira a lista de campos", request, campos);
    }
    // 400 de JSON ilegível: vírgula faltando, data em formato errado, texto
    // onde deveria ser número... Acontece ANTES do @Valid: o Jackson nem
    // conseguiu montar o DTO.
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErroDTO> tratarCorpoIlegivel(HttpMessageNotReadableException e, HttpServletRequest request) {
        // e.getMessage() traria detalhes internos do Jackson -- não vai para o cliente.
        return responder(HttpStatus.BAD_REQUEST,
                "Corpo da requisição inválido: confira o JSON e o formato das datas (yyyy-MM-ddTHH:mm:ss)",
                request, List.of());
    }
    // 409: recursos vinculados não podem ser apagados ou alterados de forma inconsistente.
    @ExceptionHandler(ConflitoException.class)
    public ResponseEntity<ErroDTO> tratarConflito(ConflitoException e, HttpServletRequest request) {
        return responder(HttpStatus.CONFLICT, e.getMessage(), request, List.of());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErroDTO> tratarIntegridade(DataIntegrityViolationException e, HttpServletRequest request) {
        return responder(HttpStatus.CONFLICT, "A operação viola uma restrição de integridade do banco.", request, List.of());
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErroDTO> tratarParametro(MethodArgumentTypeMismatchException e, HttpServletRequest request) {
        return responder(HttpStatus.BAD_REQUEST, "Parâmetro inválido: " + e.getName(), request, List.of());
    }

    // Monta o ErroDTO e a resposta HTTP -- um lugar só, igual a um mapper.
    private ResponseEntity<ErroDTO> responder(HttpStatus status, String mensagem, HttpServletRequest request, List<CampoErroDTO> campos) {
        // getReasonPhrase(): "Not Found", "Bad Request"... O timestamp é cortado
        // nos segundos: "2026-10-06T19:30:00", sem os nanossegundos do relógio.
        ErroDTO erro = new ErroDTO(status.value(), status.getReasonPhrase(), mensagem,
                request.getRequestURI(), LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS), campos);
        // O status vai na linha de status HTTP e também dentro do corpo.
        return ResponseEntity.status(status).body(erro);
    }
}
