package br.com.matriculas.academico.controller;

import br.com.matriculas.academico.application.CursoService;
import br.com.matriculas.academico.dto.CursoDto;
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
@RequestMapping(path = "/api/v1/cursos", produces = APPLICATION_JSON_VALUE)
@Tag(name = "Cursos")
class CursoController {

    private final CursoService cursos;

    CursoController(CursoService cursos) {
        this.cursos = cursos;
    }

    @PostMapping(consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Cadastra um curso")
    @RespostasOpenApi.Criado
    @RespostasOpenApi.EntradaInvalida
    ResponseEntity<CursoDto.Saida> cadastrar(@Valid @RequestBody CursoDto.Entrada entrada) {
        var curso = cursos.cadastrar(entrada);
        return RespostasRest.criado(curso.id(), curso);
    }

    @GetMapping
    @Operation(summary = "Lista os cursos")
    List<CursoDto.Saida> listar() {
        return cursos.listar();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Consulta um curso")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    CursoDto.Saida consultar(@PathVariable @Positive long id) {
        return cursos.consultar(id);
    }

    @PutMapping(path = "/{id}", consumes = APPLICATION_JSON_VALUE)
    @Operation(summary = "Edita um curso")
    @RespostasOpenApi.Ok
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoIntegridade
    CursoDto.Saida editar(@PathVariable @Positive long id, @Valid @RequestBody CursoDto.Entrada entrada) {
        return cursos.editar(id, entrada);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Exclui um curso sem disciplinas")
    @RespostasOpenApi.Excluido
    @RespostasOpenApi.EntradaInvalida
    @RespostasOpenApi.NaoEncontrado
    @RespostasOpenApi.ConflitoIntegridade
    void excluir(@PathVariable @Positive long id) {
        cursos.excluir(id);
    }
}
