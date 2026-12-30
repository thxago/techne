package br.com.matriculas.academico.controller;

import br.com.matriculas.academico.application.MatriculaService;
import br.com.matriculas.academico.domain.StatusMatricula;
import br.com.matriculas.academico.dto.MatriculaDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping(path = "/api/v1", produces = APPLICATION_JSON_VALUE)
@Tag(name = "Matriculas")
class MatriculaController {

    private static final int PAGINA_MAXIMA = 100_000;
    private static final int TAMANHO_MAXIMO = 100;
    private static final String TEM_PROXIMA = "X-Tem-Proxima-Pagina";
    private static final String DESCRICAO_PAGINA = "Ordem por ID crescente, com filtro opcional por estado. "
            + "Retorna lista vazia para uma pagina sem resultados.";

    private final MatriculaService matriculas;

    MatriculaController(MatriculaService matriculas) {
        this.matriculas = matriculas;
    }

    @PostMapping(path = "/matriculas", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Cria uma matricula pendente",
            description = "Exige turma aberta. PENDENTE nao reserva vaga, mesmo em turma lotada. "
                    + "O par aluno/turma e unico, inclusive apos cancelamento.")
    @RespostasOpenApi.Criado
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoCriacaoMatricula
    ResponseEntity<MatriculaDto.Saida> criar(@Valid @RequestBody MatriculaDto.Entrada entrada) {
        var matricula = matriculas.criar(entrada);
        return RespostasRest.criado(matricula.id(), matricula);
    }

    @GetMapping("/matriculas/{id}")
    @Operation(summary = "Consulta uma matricula")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    MatriculaDto.Saida consultar(@PathVariable @Positive long id) {
        return matriculas.consultar(id);
    }

    @PostMapping("/matriculas/{id}/confirmacao")
    @Operation(summary = "Confirma uma matricula pendente",
            description = "Exige turma aberta e menos CONFIRMADAS que a capacidade. So CONFIRMADA ocupa vaga. "
                    + "Repetir a confirmacao de uma ja confirmada nao muda o estado.")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoConfirmacaoMatricula
    MatriculaDto.Saida confirmar(@PathVariable @Positive long id) {
        return matriculas.confirmar(id);
    }

    @PostMapping("/matriculas/{id}/cancelamento")
    @Operation(summary = "Cancela uma matricula",
            description = "Aceita PENDENTE ou CONFIRMADA, inclusive em turma fechada. "
                    + "So o cancelamento de uma confirmada libera vaga. Repetir nao muda o estado.")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    MatriculaDto.Saida cancelar(@PathVariable @Positive long id) {
        return matriculas.cancelar(id);
    }

    @GetMapping("/alunos/{id}/matriculas")
    @Operation(summary = "Lista matriculas por aluno", description = DESCRICAO_PAGINA)
    @Pagina
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    ResponseEntity<List<MatriculaDto.Saida>> listarPorAluno(
            @PathVariable @Positive long id,
            @RequestParam(defaultValue = "0") @PositiveOrZero @Max(PAGINA_MAXIMA)
            @Parameter(description = "Indice da pagina, comecando em zero") int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(TAMANHO_MAXIMO)
            @Parameter(description = "Quantidade maxima de matriculas por pagina") int tamanho,
            @RequestParam(required = false) @Parameter(description = "Estado; omita para incluir todos") StatusMatricula status) {
        return pagina(matriculas.listarPorAluno(id, status, PageRequest.of(pagina, tamanho)));
    }

    @GetMapping("/turmas/{id}/matriculas")
    @Operation(summary = "Lista matriculas por turma", description = DESCRICAO_PAGINA)
    @Pagina
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    ResponseEntity<List<MatriculaDto.Saida>> listarPorTurma(
            @PathVariable @Positive long id,
            @RequestParam(defaultValue = "0") @PositiveOrZero @Max(PAGINA_MAXIMA)
            @Parameter(description = "Indice da pagina, comecando em zero") int pagina,
            @RequestParam(defaultValue = "20") @Min(1) @Max(TAMANHO_MAXIMO)
            @Parameter(description = "Quantidade maxima de matriculas por pagina") int tamanho,
            @RequestParam(required = false) @Parameter(description = "Estado; omita para incluir todos") StatusMatricula status) {
        return pagina(matriculas.listarPorTurma(id, status, PageRequest.of(pagina, tamanho)));
    }

    private static ResponseEntity<List<MatriculaDto.Saida>> pagina(Slice<MatriculaDto.Saida> pagina) {
        boolean temProxima = pagina.getNumber() < PAGINA_MAXIMA && pagina.hasNext();
        return ResponseEntity.ok().header(TEM_PROXIMA, Boolean.toString(temProxima)).body(pagina.getContent());
    }

    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.METHOD)
    @ApiResponse(responseCode = "200", description = "Pagina de matriculas no estado atual",
            headers = @Header(name = TEM_PROXIMA, description = "Indica se existe uma pagina seguinte",
                    schema = @Schema(type = "boolean")))
    private @interface Pagina {
    }
}
