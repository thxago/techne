package br.com.matriculas.academico.controller;

import br.com.matriculas.academico.application.MatriculaService;
import br.com.matriculas.academico.dto.MatriculaDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping(path = "/api/v1", produces = APPLICATION_JSON_VALUE)
@Tag(name = "Matriculas")
class MatriculaController {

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
    @Operation(summary = "Lista matriculas por aluno",
            description = "Inclui todos os estados. Retorna lista vazia quando o aluno existe e nao tem matriculas.")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    List<MatriculaDto.Saida> listarPorAluno(@PathVariable @Positive long id) {
        return matriculas.listarPorAluno(id);
    }

    @GetMapping("/turmas/{id}/matriculas")
    @Operation(summary = "Lista matriculas por turma",
            description = "Inclui todos os estados. Retorna lista vazia quando a turma existe e nao tem matriculas.")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    List<MatriculaDto.Saida> listarPorTurma(@PathVariable @Positive long id) {
        return matriculas.listarPorTurma(id);
    }
}
