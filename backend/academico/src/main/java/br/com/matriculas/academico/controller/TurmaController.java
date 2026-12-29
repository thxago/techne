package br.com.matriculas.academico.controller;

import br.com.matriculas.academico.application.TurmaService;
import br.com.matriculas.academico.dto.TurmaDto;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping(path = "/api/v1/turmas", produces = APPLICATION_JSON_VALUE)
@Tag(name = "Turmas")
class TurmaController {

    private final TurmaService turmas;

    TurmaController(TurmaService turmas) {
        this.turmas = turmas;
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Cadastra uma turma")
    @RespostasOpenApi.Criado
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoIntegridade
    ResponseEntity<TurmaDto.Saida> cadastrar(@Valid @RequestBody TurmaDto.Entrada entrada) {
        var turma = turmas.cadastrar(entrada);
        return RespostasRest.criado(turma.id(), turma);
    }

    @GetMapping
    @Operation(summary = "Lista as turmas")
    List<TurmaDto.Saida> listar() {
        return turmas.listar();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta uma turma")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    TurmaDto.Saida consultar(@PathVariable @Positive long id) {
        return turmas.consultar(id);
    }

    @PutMapping(path = "/{id}", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Edita a turma, inclusive para fechar ou reabrir",
            description = "As matriculas mantem seus estados. A capacidade precisa cobrir as confirmadas.")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoTurma
    TurmaDto.Saida editar(@PathVariable @Positive long id, @Valid @RequestBody TurmaDto.Entrada entrada) {
        return turmas.editar(id, entrada);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Exclui uma turma sem matriculas")
    @RespostasOpenApi.Excluido
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoIntegridade
    void excluir(@PathVariable @Positive long id) {
        turmas.excluir(id);
    }
}
