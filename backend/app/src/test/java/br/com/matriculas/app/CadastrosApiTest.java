package br.com.matriculas.app;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
@ActiveProfiles("sem-broker")
class CadastrosApiTest {

    private static final String ALUNOS = "/api/v1/alunos";
    private static final String CURSOS = "/api/v1/cursos";
    private static final String DISCIPLINAS = "/api/v1/disciplinas";
    private static final String TURMAS = "/api/v1/turmas";
    private static final long INEXISTENTE = Long.MAX_VALUE;

    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @LocalServerPort
    private int port;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @BeforeEach
    void limparCadastros() {
        jdbc.execute("""
                truncate academico.matriculas, academico.turmas, academico.disciplinas,
                         academico.cursos, academico.alunos
                """);
    }

    @AfterEach
    void fecharCliente() {
        http.close();
    }

    @Test
    void gerenciaAlunos() throws Exception {
        verificaCrud(ALUNOS, """
                {"nome":"Ana Silva","email":"ana@example.test"}
                """, """
                {"nome":"Ana Lima","email":"ana.lima@example.test"}
                """);
    }

    @Test
    void gerenciaCursos() throws Exception {
        verificaCrud(CURSOS, """
                {"nome":"Engenharia"}
                """, """
                {"nome":"Computacao"}
                """);
    }

    @Test
    void gerenciaDisciplinasEAtualizaOCursoRelacionado() throws Exception {
        long curso = curso();
        long novoCurso = curso();
        verificaCrud(DISCIPLINAS, disciplina("Algoritmos", curso), disciplina("Redes", novoCurso));
    }

    @Test
    void gerenciaTurmasEAtualizaADisciplinaRelacionada() throws Exception {
        long disciplina = disciplina();
        long novaDisciplina = disciplina();
        verificaCrud(TURMAS, turma("ALG-01", disciplina, 4, "ABERTA"),
                turma("RED-01", novaDisciplina, 5, "FECHADA"));
    }

    @ParameterizedTest
    @MethodSource("entradasInvalidas")
    void informaCamposInvalidos(String metodo, String caminho, String entrada, List<String> campos)
            throws Exception {
        var problema = verificaProblema(enviar(metodo, caminho, entrada), 400, caminho, "ENTRADA_INVALIDA");
        assertThat(problema.path("fieldErrors"))
                .allSatisfy(erro -> assertThat(erro.path("message").asString()).isNotBlank())
                .extracting(erro -> erro.path("field").asString())
                .containsExactlyInAnyOrderElementsOf(campos);
    }

    private static Stream<Arguments> entradasInvalidas() {
        return Stream.of(
                Arguments.of("POST", ALUNOS, """
                        {"nome":"  ","email":"sem-arroba"}
                        """, List.of("nome", "email")),
                Arguments.of("POST", ALUNOS, "{}", List.of("nome", "email")),
                Arguments.of("POST", CURSOS, """
                        {"nome":"%s"}
                        """.formatted("a".repeat(161)), List.of("nome")),
                Arguments.of("POST", CURSOS, "{\"nome\":42}", List.of("nome")),
                Arguments.of("POST", ALUNOS, """
                        {"nome":true,"email":"ana@example.test"}
                        """, List.of("nome")),
                Arguments.of("POST", DISCIPLINAS, disciplina("Algoritmos", 0), List.of("cursoId")),
                Arguments.of("POST", TURMAS, """
                        {"codigo":"%s","disciplinaId":1,"capacidade":0}
                        """.formatted("A".repeat(41)), List.of("codigo", "capacidade", "status")),
                Arguments.of("POST", TURMAS, turma("ALG-01", 1, 2, "ENCERRADA"), List.of("status")),
                Arguments.of("POST", TURMAS, """
                        {"codigo":"ALG-01","disciplinaId":1,"capacidade":2,"status":1}
                        """, List.of("status")),
                Arguments.of("POST", TURMAS, """
                        {"codigo":"ALG-01","disciplinaId":1,"capacidade":1.5,"status":"ABERTA"}
                        """, List.of("capacidade")),
                Arguments.of("POST", ALUNOS, "{\"nome\":", List.of("body")),
                Arguments.of("POST", CURSOS, "", List.of("body")),
                Arguments.of("GET", ALUNOS + "/-1", null, List.of("id")),
                Arguments.of("GET", CURSOS + "/texto", null, List.of("id")));
    }

    @Test
    void rejeitaReferenciasInexistentesNoCadastroENaEdicao() throws Exception {
        var entradaDisciplina = disciplina("Redes", INEXISTENTE);
        var entradaTurma = turma("RED-01", INEXISTENTE, 5, "ABERTA");
        verificaProblema(enviar("POST", DISCIPLINAS, entradaDisciplina), 404,
                DISCIPLINAS, "RECURSO_NAO_ENCONTRADO");
        verificaProblema(enviar("POST", TURMAS, entradaTurma), 404, TURMAS, "RECURSO_NAO_ENCONTRADO");
        assertThat(json(enviar("GET", DISCIPLINAS, null), 200)).isEmpty();
        assertThat(json(enviar("GET", TURMAS, null), 200)).isEmpty();

        var disciplina = cadastrar(DISCIPLINAS, disciplina("Algoritmos", curso()));
        var turma = cadastrar(TURMAS, turma("ALG-01", id(disciplina), 4, "ABERTA"));
        verificaEdicaoRejeitada(DISCIPLINAS, disciplina, entradaDisciplina);
        verificaEdicaoRejeitada(TURMAS, turma, entradaTurma);
    }

    @Test
    void impedeExclusaoDosQuatroCadastrosEnquantoExistiremVinculos() throws Exception {
        long aluno = aluno("Ana");
        long curso = curso();
        long disciplina = id(cadastrar(DISCIPLINAS, disciplina("Algoritmos", curso)));
        long turma = id(cadastrar(TURMAS, turma("ALG-01", disciplina, 2, "ABERTA")));
        vincularMatricula(aluno, turma, "CANCELADA");

        for (var caminho : List.of(ALUNOS + "/" + aluno, CURSOS + "/" + curso, DISCIPLINAS + "/" + disciplina,
                TURMAS + "/" + turma)) {
            verificaProblema(enviar("DELETE", caminho, null), 409, caminho, "CONFLITO_INTEGRIDADE");
            json(enviar("GET", caminho, null), 200);
        }
        assertThat(estadosDasMatriculas(turma)).containsExactly("CANCELADA");
    }

    @Test
    void fechaEReabreTurmaSemAlterarMatriculasESoContaAsConfirmadas() throws Exception {
        long disciplina = disciplina();
        long turma = id(cadastrar(TURMAS, turma("ALG-01", disciplina, 4, "ABERTA")));
        vincularMatricula(aluno("Ana"), turma, "CONFIRMADA");
        vincularMatricula(aluno("Bia"), turma, "CONFIRMADA");
        vincularMatricula(aluno("Caio"), turma, "PENDENTE");
        vincularMatricula(aluno("Dani"), turma, "CANCELADA");
        var caminho = TURMAS + "/" + turma;

        var fechada = json(enviar("PUT", caminho, turma("ALG-01", disciplina, 4, "FECHADA")), 200);
        assertThat(fechada.path("status").asString()).isEqualTo("FECHADA");

        verificaProblema(enviar("PUT", caminho, turma("OUTRA", disciplina, 1, "ABERTA")), 409,
                caminho, "CAPACIDADE_INSUFICIENTE");
        assertThat(json(enviar("GET", caminho, null), 200)).isEqualTo(fechada);

        var reaberta = json(enviar("PUT", caminho, turma("ALG-01", disciplina, 2, "ABERTA")), 200);
        assertThat(reaberta.path("capacidade").asInt()).isEqualTo(2);
        assertThat(reaberta.path("status").asString()).isEqualTo("ABERTA");
        assertThat(json(enviar("GET", caminho, null), 200)).isEqualTo(reaberta);
        assertThat(estadosDasMatriculas(turma)).containsExactly("CONFIRMADA", "CONFIRMADA", "PENDENTE", "CANCELADA");
    }

    @Test
    void publicaSwaggerUiEEspecificacaoComContratosDeCadastroEDosProblemas() throws Exception {
        var redirecionamento = enviar("GET", "/swagger-ui.html", null);
        assertThat(redirecionamento.statusCode()).isBetween(300, 399);
        var location = redirecionamento.headers().firstValue("Location").orElseThrow();
        var pagina = enviar("GET", redirecionamento.request().uri().resolve(location).getRawPath(), null);
        assertThat(pagina.statusCode()).isEqualTo(200);
        assertThat(pagina.body()).contains("Swagger UI", "swagger-ui-bundle.js");
        var config = json(enviar("GET", "/v3/api-docs/swagger-config", null), 200);
        assertThat(config.path("url").asString()).isEqualTo("/v3/api-docs");

        var especificacao = json(enviar("GET", "/v3/api-docs", null), 200);
        assertThat(especificacao.at("/info/version").asString()).isEqualTo("v1");
        var caminhos = especificacao.path("paths");
        var esquemas = especificacao.at("/components/schemas");
        for (var recurso : Map.of(ALUNOS, "Aluno", CURSOS, "Curso", DISCIPLINAS, "Disciplina", TURMAS, "Turma")
                .entrySet()) {
            var colecao = caminhos.path(recurso.getKey());
            var detalhe = caminhos.path(recurso.getKey() + "/{id}");
            var entrada = "#/components/schemas/" + recurso.getValue() + "Entrada";
            var saida = "#/components/schemas/" + recurso.getValue() + "Saida";
            var schemaJson = "/content/application~1json/schema";
            assertThat(colecao.at("/get/responses/200" + schemaJson + "/items/$ref").asString()).isEqualTo(saida);
            assertThat(colecao.at("/post/requestBody" + schemaJson + "/$ref").asString()).isEqualTo(entrada);
            assertThat(colecao.at("/post/responses/201" + schemaJson + "/$ref").asString()).isEqualTo(saida);
            assertThat(colecao.at("/post/responses/201/headers/Location").isObject()).isTrue();
            assertThat(detalhe.at("/get/responses/200" + schemaJson + "/$ref").asString()).isEqualTo(saida);
            assertThat(detalhe.at("/put/requestBody" + schemaJson + "/$ref").asString()).isEqualTo(entrada);
            assertThat(detalhe.at("/put/responses/200" + schemaJson + "/$ref").asString()).isEqualTo(saida);
            assertThat(detalhe.at("/delete/responses/204").isObject()).isTrue();
            assertThat(detalhe.at("/delete/responses/204/content").isMissingNode()).isTrue();
            verificaProblemaDocumentado(colecao.path("post"), 400);
            verificaProblemaDocumentado(detalhe.path("get"), 404);
            verificaProblemaDocumentado(detalhe.path("delete"), 409);
        }
        assertThat(esquemas.at("/AlunoEntrada/properties/email/format").asString()).isEqualTo("email");
        assertThat(esquemas.at("/AlunoEntrada/properties/nome/maxLength").asInt()).isEqualTo(160);
        assertThat(esquemas.at("/TurmaEntrada/properties/status/enum")).extracting(JsonNode::asString)
                .containsExactlyInAnyOrder("ABERTA", "FECHADA");
        assertThat(esquemas.at("/ProblemaApi/properties/fieldErrors/type").asString()).isEqualTo("array");
        assertThat(esquemas.at("/ProblemaApi/properties/correlationId/type").asString()).isEqualTo("string");
        var conflitoTurma = caminhos.path(TURMAS + "/{id}").at("/put/responses/409/description").asString();
        assertThat(conflitoTurma).contains("CAPACIDADE_INSUFICIENTE");
    }

    private static void verificaProblemaDocumentado(JsonNode operacao, int status) {
        var conteudo = operacao.at("/responses/" + status + "/content/application~1problem+json");
        assertThat(conteudo.at("/schema/$ref").asString()).isEqualTo("#/components/schemas/ProblemaApi");
        assertThat(conteudo.path("examples").isEmpty()).isFalse();
    }

    private void verificaCrud(String colecao, String entrada, String edicao) throws Exception {
        assertThat(json(enviar("GET", colecao, null), 200)).isEmpty();
        var criado = cadastrar(colecao, entrada);
        var caminho = colecao + "/" + id(criado);
        verificaDados(criado, entrada);
        assertThat(json(enviar("GET", caminho, null), 200)).isEqualTo(criado);
        assertThat(json(enviar("GET", colecao, null), 200)).containsExactly(criado);

        var atualizado = json(enviar("PUT", caminho, edicao), 200);
        assertThat(id(atualizado)).isEqualTo(id(criado));
        verificaDados(atualizado, edicao);
        assertThat(json(enviar("GET", caminho, null), 200)).isEqualTo(atualizado);

        var excluido = enviar("DELETE", caminho, null);
        assertThat(excluido.statusCode()).isEqualTo(204);
        assertThat(excluido.body()).isEmpty();
        verificaProblema(enviar("GET", caminho, null), 404, caminho, "RECURSO_NAO_ENCONTRADO");
        assertThat(json(enviar("GET", colecao, null), 200)).isEmpty();
    }

    private void verificaDados(JsonNode resposta, String entrada) {
        var dados = ((ObjectNode) resposta).deepCopy();
        dados.remove("id");
        assertThat(dados).isEqualTo(jsonMapper.readTree(entrada));
    }

    private void verificaEdicaoRejeitada(String colecao, JsonNode cadastro, String entrada) throws Exception {
        var caminho = colecao + "/" + id(cadastro);
        verificaProblema(enviar("PUT", caminho, entrada), 404, caminho, "RECURSO_NAO_ENCONTRADO");
        assertThat(json(enviar("GET", caminho, null), 200)).isEqualTo(cadastro);
    }

    private JsonNode cadastrar(String colecao, String entrada) throws Exception {
        var resposta = enviar("POST", colecao, entrada);
        var cadastro = json(resposta, 201);
        var localizacao = URI.create(resposta.headers().firstValue("Location").orElseThrow());
        assertThat(id(cadastro)).isPositive();
        assertThat(localizacao.getPath()).isEqualTo(colecao + "/" + id(cadastro));
        return cadastro;
    }

    private long aluno(String nome) throws Exception {
        return id(cadastrar(ALUNOS, """
                {"nome":"%s","email":"%s@example.test"}
                """.formatted(nome, nome)));
    }

    private long curso() throws Exception {
        return id(cadastrar(CURSOS, """
                {"nome":"Engenharia"}
                """));
    }

    private long disciplina() throws Exception {
        return id(cadastrar(DISCIPLINAS, disciplina("Algoritmos", curso())));
    }

    private void vincularMatricula(long aluno, long turma, String status) {
        jdbc.update("insert into academico.matriculas (aluno_id, turma_id, status) values (?, ?, ?)",
                aluno, turma, status);
    }

    private List<String> estadosDasMatriculas(long turma) {
        return jdbc.queryForList("select status from academico.matriculas where turma_id = ? order by id",
                String.class, turma);
    }

    private static String disciplina(String nome, long cursoId) {
        return """
                {"nome":"%s","cursoId":%d}
                """.formatted(nome, cursoId);
    }

    private static String turma(String codigo, long disciplinaId, int capacidade, String status) {
        return """
                {"codigo":"%s","disciplinaId":%d,"capacidade":%d,"status":"%s"}
                """.formatted(codigo, disciplinaId, capacidade, status);
    }

    private static long id(JsonNode cadastro) {
        return cadastro.path("id").asLong();
    }

    private JsonNode verificaProblema(HttpResponse<String> resposta, int status, String caminho, String codigo) {
        assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(status);
        assertThat(resposta.headers().firstValue("Content-Type")).hasValueSatisfying(
                tipo -> assertThat(tipo).startsWith("application/problem+json"));
        var problema = jsonMapper.readTree(resposta.body());
        assertThat(problema.path("status").asInt()).isEqualTo(status);
        assertThat(problema.path("instance").asString()).isEqualTo(caminho);
        assertThat(problema.path("code").asString()).isEqualTo(codigo);
        assertThat(problema.path("title").asString()).isNotBlank();
        assertThat(problema.path("detail").asString()).isNotBlank();
        assertThat(problema.path("fieldErrors").isArray()).isTrue();
        assertThat(resposta.body()).doesNotContain("\"trace\"", "\"exception\"", "org.postgresql", "org.hibernate");
        return problema;
    }

    private JsonNode json(HttpResponse<String> resposta, int status) {
        assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(status);
        assertThat(resposta.headers().firstValue("Content-Type")).hasValueSatisfying(
                tipo -> assertThat(tipo).startsWith("application/json"));
        return jsonMapper.readTree(resposta.body());
    }

    private HttpResponse<String> enviar(String metodo, String caminho, String corpo)
            throws IOException, InterruptedException {
        var requisicao = HttpRequest.newBuilder(URI.create("http://localhost:" + port + caminho))
                .timeout(Duration.ofSeconds(10));
        if (corpo != null) {
            requisicao.header("Content-Type", "application/json");
        }
        var conteudo = corpo == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(corpo);
        return http.send(requisicao.method(metodo, conteudo).build(), HttpResponse.BodyHandlers.ofString());
    }
}
