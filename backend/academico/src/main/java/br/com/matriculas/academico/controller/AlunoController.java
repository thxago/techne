package br.com.matriculas.academico.controller;

import br.com.matriculas.academico.application.AlunoService;
import br.com.matriculas.academico.dto.AlunoDto;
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
@RequestMapping(path = "/api/v1/alunos", produces = APPLICATION_JSON_VALUE)
@Tag(name = "Alunos")
class AlunoController {

    private final AlunoService alunos;

    AlunoController(AlunoService alunos) {
        this.alunos = alunos;
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Cadastra um aluno")
    @RespostasOpenApi.Criado
    @RespostasOpenApi.EntradaInvalida
    ResponseEntity<AlunoDto.Saida> cadastrar(@Valid @RequestBody AlunoDto.Entrada entrada) {
        var aluno = alunos.cadastrar(entrada);
        return RespostasRest.criado(aluno.id(), aluno);
    }

    @GetMapping
    @Operation(summary = "Lista os alunos")
    List<AlunoDto.Saida> listar() {
        return alunos.listar();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta um aluno")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    AlunoDto.Saida consultar(@PathVariable @Positive long id) {
        return alunos.consultar(id);
    }

    @PutMapping(path = "/{id}", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Edita um aluno")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoIntegridade
    AlunoDto.Saida editar(@PathVariable @Positive long id, @Valid @RequestBody AlunoDto.Entrada entrada) {
        return alunos.editar(id, entrada);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Exclui um aluno sem matriculas")
    @RespostasOpenApi.Excluido
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoIntegridade
    void excluir(@PathVariable @Positive long id) {
        alunos.excluir(id);
    }
}
