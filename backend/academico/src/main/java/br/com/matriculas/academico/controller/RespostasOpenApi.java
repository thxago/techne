package br.com.matriculas.academico.controller;

import br.com.matriculas.academico.dto.ProblemaApi;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE;

final class RespostasOpenApi {

    private static final String CONFLITO_INTEGRIDADE = """
            {
              "status": 409, "title": "Conflito com o estado atual", "code": "CONFLITO_INTEGRIDADE",
              "detail": "Remova os registros vinculados antes de excluir este cadastro.",
              "instance": "/api/v1/turmas/1", "correlationId": "avaliacao-123", "fieldErrors": []
            }
            """;

    private static final String TURMA_FECHADA = """
            {
              "status": 409, "title": "Conflito com o estado atual", "code": "TURMA_FECHADA",
              "detail": "A turma precisa estar aberta para criar ou confirmar uma matricula.",
              "instance": "/api/v1/matriculas", "correlationId": "avaliacao-123", "fieldErrors": []
            }
            """;

    private RespostasOpenApi() {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @ApiResponse(responseCode = "200", description = "Cadastro retornado", useReturnTypeSchema = true)
    @interface Ok {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @ApiResponse(responseCode = "201", description = "Cadastro criado", useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "URI do cadastro criado",
                    schema = @Schema(type = "string", format = "uri")))
    @interface Criado {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @ApiResponse(responseCode = "204", description = "Cadastro excluido", content = @Content)
    @interface Excluido {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @ApiResponse(responseCode = "400", description = "ENTRADA_INVALIDA: revise fieldErrors",
            content = @Content(mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemaApi.class),
                    examples = @ExampleObject(name = "Campo obrigatorio", value = """
                            {
                              "status": 400, "title": "Entrada com erro", "code": "ENTRADA_INVALIDA",
                              "detail": "Revise o formato e os valores informados.",
                              "instance": "/api/v1/alunos",
                              "correlationId": "avaliacao-123",
                              "fieldErrors": [{"field": "nome", "message": "must not be blank"}]
                            }
                            """)))
    @interface EntradaInvalida {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @ApiResponse(responseCode = "404", description = "RECURSO_NAO_ENCONTRADO: cadastro ou vinculo inexistente",
            content = @Content(mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemaApi.class),
                    examples = @ExampleObject(name = "Cadastro inexistente", value = """
                            {
                              "status": 404, "title": "Cadastro inexistente", "code": "RECURSO_NAO_ENCONTRADO",
                              "detail": "Aluno de ID 1 inexistente.", "instance": "/api/v1/alunos/1",
                              "correlationId": "avaliacao-123",
                              "fieldErrors": []
                            }
                            """)))
    @interface NaoEncontrado {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @ApiResponse(responseCode = "409", description = "CONFLITO_INTEGRIDADE: cadastro com vinculos ou concorrente",
            content = @Content(mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemaApi.class),
                    examples = @ExampleObject(name = "Exclusao bloqueada", value = CONFLITO_INTEGRIDADE)))
    @interface ConflitoIntegridade {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @ApiResponse(responseCode = "409", description = "CAPACIDADE_INSUFICIENTE ou CONFLITO_INTEGRIDADE",
            content = @Content(mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemaApi.class),
                    examples = {
                        @ExampleObject(name = "Capacidade menor que a ocupacao", value = """
                                {
                                  "status": 409, "title": "Conflito com o estado atual",
                                  "code": "CAPACIDADE_INSUFICIENTE",
                                  "detail": "A capacidade precisa acomodar as 2 vagas ocupadas.",
                                  "instance": "/api/v1/turmas/1", "correlationId": "avaliacao-123", "fieldErrors": []
                                }
                                """),
                        @ExampleObject(name = "Integridade", value = CONFLITO_INTEGRIDADE)
                    }))
    @interface ConflitoTurma {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @ApiResponse(responseCode = "409", description = "TURMA_FECHADA, MATRICULA_DUPLICADA ou CONFLITO_INTEGRIDADE",
            content = @Content(mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemaApi.class),
                    examples = {
                        @ExampleObject(name = "Turma fechada", value = TURMA_FECHADA),
                        @ExampleObject(name = "Matricula duplicada", value = """
                                {
                                  "status": 409, "title": "Conflito com o estado atual", "code": "MATRICULA_DUPLICADA",
                                  "detail": "Ja existe uma matricula para este aluno e esta turma, mesmo que cancelada.",
                                  "instance": "/api/v1/matriculas", "correlationId": "avaliacao-123", "fieldErrors": []
                                }
                                """)
                    }))
    @interface ConflitoCriacaoMatricula {
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @ApiResponse(responseCode = "409", description = "TURMA_FECHADA, SEM_VAGAS ou TRANSICAO_INVALIDA",
            content = @Content(mediaType = APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemaApi.class),
                    examples = {
                        @ExampleObject(name = "Turma fechada", value = TURMA_FECHADA),
                        @ExampleObject(name = "Sem vagas", value = """
                                {
                                  "status": 409, "title": "Conflito com o estado atual", "code": "SEM_VAGAS",
                                  "detail": "Todas as vagas da turma estao ocupadas por matriculas confirmadas.",
                                  "instance": "/api/v1/matriculas/1/confirmacao",
                                  "correlationId": "avaliacao-123", "fieldErrors": []
                                }
                                """),
                        @ExampleObject(name = "Matricula cancelada", value = """
                                {
                                  "status": 409, "title": "Conflito com o estado atual", "code": "TRANSICAO_INVALIDA",
                                  "detail": "Uma matricula cancelada nao pode ser confirmada.",
                                  "instance": "/api/v1/matriculas/1/confirmacao",
                                  "correlationId": "avaliacao-123", "fieldErrors": []
                                }
                                """)
                    }))
    @interface ConflitoConfirmacaoMatricula {
    }
}
