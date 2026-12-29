package br.com.matriculas.academico.controller;

import br.com.matriculas.academico.application.DisciplinaService;
import br.com.matriculas.academico.dto.DisciplinaDto;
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
@RequestMapping(path = "/api/v1/disciplinas", produces = APPLICATION_JSON_VALUE)
@Tag(name = "Disciplinas")
class DisciplinaController {

    private final DisciplinaService disciplinas;

    DisciplinaController(DisciplinaService disciplinas) {
        this.disciplinas = disciplinas;
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Cadastra uma disciplina")
    @RespostasOpenApi.Criado
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoIntegridade
    ResponseEntity<DisciplinaDto.Saida> cadastrar(@Valid @RequestBody DisciplinaDto.Entrada entrada) {
        var disciplina = disciplinas.cadastrar(entrada);
        return RespostasRest.criado(disciplina.id(), disciplina);
    }

    @GetMapping
    @Operation(summary = "Lista as disciplinas")
    List<DisciplinaDto.Saida> listar() {
        return disciplinas.listar();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta uma disciplina")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    DisciplinaDto.Saida consultar(@PathVariable @Positive long id) {
        return disciplinas.consultar(id);
    }

    @PutMapping(path = "/{id}", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Edita uma disciplina")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoIntegridade
    DisciplinaDto.Saida editar(@PathVariable @Positive long id, @Valid @RequestBody DisciplinaDto.Entrada entrada) {
        return disciplinas.editar(id, entrada);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Exclui uma disciplina sem turmas")
    @RespostasOpenApi.Excluido
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoIntegridade
    void excluir(@PathVariable @Positive long id) {
        disciplinas.excluir(id);
    }
}
