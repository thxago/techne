package br.com.matriculas.academico.controller;

import br.com.matriculas.academico.application.ConflitoAcademicoException;
import br.com.matriculas.academico.application.RecursoNaoEncontradoException;
import br.com.matriculas.academico.domain.RegraMatriculaException;
import br.com.matriculas.academico.dto.ProblemaApi;
import br.com.matriculas.academico.dto.ProblemaApi.ErroCampo;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter.MeterProvider;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.core.JacksonException;

import java.util.List;
import java.util.Objects;

import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON;

@RestControllerAdvice
class TratamentoErrosApi extends ResponseEntityExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(TratamentoErrosApi.class);
    private final MeterProvider<Counter> conflitos;

    TratamentoErrosApi(MeterRegistry metricas) {
        this.conflitos = Counter.builder("matriculas.conflitos")
                .description("Conflitos nas regras de matricula retornados pela API").withRegistry(metricas);
    }

    @ExceptionHandler(RecursoNaoEncontradoException.class)
    ResponseEntity<ProblemaApi> recursoNaoEncontrado(RecursoNaoEncontradoException erro, HttpServletRequest request) {
        return responder(HttpStatus.NOT_FOUND, "Cadastro inexistente", erro.getMessage(),
                "RECURSO_NAO_ENCONTRADO", request);
    }

    @ExceptionHandler(ConflitoAcademicoException.class)
    ResponseEntity<ProblemaApi> conflitoAcademico(ConflitoAcademicoException erro, HttpServletRequest request) {
        return conflito(erro.getMessage(), erro.getCode(), request);
    }

    @ExceptionHandler(RegraMatriculaException.class)
    ResponseEntity<ProblemaApi> conflitoMatricula(RegraMatriculaException erro, HttpServletRequest request) {
        var codigo = erro.getMotivo().name();
        conflitos.withTag("motivo", codigo).increment();
        return conflito(erro.getMessage(), codigo, request);
    }

    @ExceptionHandler({DataIntegrityViolationException.class, OptimisticLockingFailureException.class})
    ResponseEntity<ProblemaApi> conflitoDePersistencia(HttpServletRequest request) {
        return conflito(
                "A operacao conflita com dados existentes. Consulte o estado atual antes de tentar novamente.",
                "CONFLITO_INTEGRIDADE", request);
    }

    @ExceptionHandler({CannotCreateTransactionException.class, DataAccessResourceFailureException.class})
    ResponseEntity<ProblemaApi> persistenciaIndisponivel(HttpServletRequest request) {
        LOG.warn("Conexao com o banco indisponivel para a API");
        return responder(HttpStatus.SERVICE_UNAVAILABLE, "Banco indisponivel",
                "O banco nao pode atender a requisicao no momento.", "BANCO_INDISPONIVEL", request);
    }

    @Override
    protected @Nullable ResponseEntity<Object> handleExceptionInternal(
            @NonNull Exception erro, @Nullable Object corpo, @NonNull HttpHeaders headers,
            @NonNull HttpStatusCode status, @NonNull WebRequest request) {
        var instance = ((ServletWebRequest) request).getRequest().getRequestURI();
        var correlationId = MDC.get("correlationId");
        var problema = switch (status.value()) {
            case 400 -> new ProblemaApi(400, "Entrada com erro", "Revise o formato e os valores informados.",
                    instance, "ENTRADA_INVALIDA", correlationId, errosDeEntrada(erro));
            case 404 -> new ProblemaApi(404, "Recurso inexistente", "Confira o endereco solicitado.",
                    instance, "RECURSO_NAO_ENCONTRADO", correlationId, List.of());
            default -> new ProblemaApi(status.value(), "Falha na requisicao", "A requisicao nao pode ser atendida.",
                    instance, "ERRO_HTTP_" + status.value(), correlationId, List.of());
        };
        var resposta = new HttpHeaders();
        resposta.putAll(headers);
        resposta.setContentType(APPLICATION_PROBLEM_JSON);
        return super.handleExceptionInternal(erro, problema, resposta, status, request);
    }

    private static List<ErroCampo> errosDeEntrada(Exception erro) {
        return switch (erro) {
            case MethodArgumentNotValidException validacao -> validacao.getBindingResult().getFieldErrors().stream()
                    .map(campo -> new ErroCampo(campo.getField(), mensagem(campo.getDefaultMessage())))
                    .toList();
            case HandlerMethodValidationException validacao -> validacao.getParameterValidationResults().stream()
                    .flatMap(parametro -> parametro.getResolvableErrors().stream().map(violacao -> new ErroCampo(
                            Objects.requireNonNullElse(parametro.getMethodParameter().getParameterName(), "id"),
                            mensagem(violacao.getDefaultMessage()))))
                    .toList();
            case MethodArgumentTypeMismatchException conversao ->
                    List.of(new ErroCampo(conversao.getName(), switch (conversao.getName()) {
                        case "pagina", "tamanho" -> "Informe um numero inteiro.";
                        case "status" -> "Use PENDENTE, CONFIRMADA ou CANCELADA.";
                        default -> "Informe um identificador inteiro positivo.";
                    }));
            case HttpMessageNotReadableException leitura -> erroDeLeitura(leitura);
            default -> List.of();
        };
    }

    private static List<ErroCampo> erroDeLeitura(HttpMessageNotReadableException erro) {
        if (erro.getCause() instanceof JacksonException leitura && !leitura.getPath().isEmpty()) {
            var campo = leitura.getPath().getFirst().getPropertyName();
            if (campo != null) {
                return List.of(new ErroCampo(campo, "Confira o tipo e o valor deste campo."));
            }
        }
        return List.of(new ErroCampo("body", "Informe um objeto JSON valido."));
    }

    private static String mensagem(@Nullable String mensagem) {
        return Objects.requireNonNullElse(mensagem, "Confira o valor deste campo.");
    }

    private static ResponseEntity<ProblemaApi> conflito(String detalhe, String codigo, HttpServletRequest request) {
        LOG.atInfo().addKeyValue("code", codigo).addKeyValue("httpStatus", HttpStatus.CONFLICT.value())
                .log("Conflito academico");
        return responder(HttpStatus.CONFLICT, "Conflito com o estado atual", detalhe, codigo, request);
    }

    private static ResponseEntity<ProblemaApi> responder(HttpStatus status, String titulo, String detalhe,
            String codigo, HttpServletRequest request) {
        var problema = new ProblemaApi(status.value(), titulo, detalhe, request.getRequestURI(), codigo,
                MDC.get("correlationId"), List.of());
        return ResponseEntity.status(status).contentType(APPLICATION_PROBLEM_JSON).body(problema);
    }
}
