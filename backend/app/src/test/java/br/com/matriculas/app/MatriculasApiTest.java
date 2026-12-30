package br.com.matriculas.app;

import br.com.matriculas.academico.application.MatriculaService;
import br.com.matriculas.academico.domain.StatusMatricula;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
@ActiveProfiles("sem-broker")
class MatriculasApiTest {

    private static final String ALUNOS = "/api/v1/alunos";
    private static final String TURMAS = "/api/v1/turmas";
    private static final String MATRICULAS = "/api/v1/matriculas";
    private static final long INEXISTENTE = Long.MAX_VALUE;

    @Autowired
    private JsonMapper jsonMapper;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private MatriculaService servico;
    @PersistenceContext
    private EntityManager entityManager;
    @LocalServerPort
    private int port;

    private SessaoTeste sessao;

    @BeforeEach
    void entrar() throws IOException, InterruptedException {
        sessao = SessaoTeste.gestor(port);
    }

    @AfterEach
    void fecharCliente() {
        if (sessao != null) {
            sessao.close();
        }
    }

    @Test
    void cancelaSemLiberarVagaExtraEListaOsEstadosPersistidos() throws Exception {
        long turma = id(cadastrarTurma(1));
        long ana = cadastrarAluno("Ana");
        long primeira = criarMatricula(ana, turma);
        confirmar(primeira);

        long segunda = criarMatricula(cadastrarAluno("Bia"), turma);
        long terceira = criarMatricula(cadastrarAluno("Caio"), turma);
        long quarta = criarMatricula(cadastrarAluno("Dani"), turma);
        cancelar(terceira);
        problema(enviar(acao(segunda, "confirmacao")), 409, "SEM_VAGAS");
        assertThat(estado(primeira)).isEqualTo("CONFIRMADA");
        assertThat(estado(segunda)).isEqualTo("PENDENTE");
        assertThat(confirmadas(turma)).isEqualTo(1);

        var cancelada = cancelar(primeira);
        assertThat(cancelar(primeira)).isEqualTo(cancelada);
        assertThat(confirmadas(turma)).isZero();
        var confirmada = confirmar(segunda);
        assertThat(confirmar(segunda)).isEqualTo(confirmada);
        assertThat(confirmadas(turma)).isEqualTo(1);

        long outraTurma = id(cadastrarTurma(1));
        long outraMatricula = criarMatricula(ana, outraTurma);
        assertThat(buscar(TURMAS + "/" + turma + "/matriculas"))
                .containsExactly(buscarMatricula(primeira), buscarMatricula(segunda),
                        buscarMatricula(terceira), buscarMatricula(quarta))
                .extracting(item -> item.path("status").asString())
                .containsExactly("CANCELADA", "CONFIRMADA", "CANCELADA", "PENDENTE");
        assertThat(buscar(ALUNOS + "/" + ana + "/matriculas"))
                .containsExactly(cancelada, buscarMatricula(outraMatricula));
    }

    @Test
    void turmaFechadaECancelamentoRespeitamOsConflitosDoCiclo() throws Exception {
        var turma = cadastrarTurma(1);
        long ana = cadastrarAluno("Ana");
        long bia = cadastrarAluno("Bia");
        long confirmada = criarMatricula(ana, id(turma));
        long pendente = criarMatricula(bia, id(turma));
        var estadoConfirmado = confirmar(confirmada);
        json(enviar(editarTurma(turma, "FECHADA")), 200);

        problema(enviar(novaMatricula(cadastrarAluno("Caio"), id(turma))), 409, "TURMA_FECHADA");
        problema(enviar(acao(pendente, "confirmacao")), 409, "TURMA_FECHADA");
        assertThat(estado(pendente)).isEqualTo("PENDENTE");
        assertThat(confirmar(confirmada)).isEqualTo(estadoConfirmado);
        assertThat(cancelar(confirmada).path("status").asString()).isEqualTo("CANCELADA");
        assertThat(confirmadas(id(turma))).isZero();
        problema(enviar(acao(confirmada, "confirmacao")), 409, "TRANSICAO_INVALIDA");
        assertThat(estado(confirmada)).isEqualTo("CANCELADA");

        json(enviar(editarTurma(turma, "ABERTA")), 200);
        problema(enviar(novaMatricula(ana, id(turma))), 409, "MATRICULA_DUPLICADA");
        confirmar(pendente);
        assertThat(buscar(ALUNOS + "/" + ana + "/matriculas")).containsExactly(buscarMatricula(confirmada));
    }

    @Test
    void metricasContamSomenteConfirmacoesComCommitEMostramConflitoPorRota() throws Exception {
        var caminhoConfirmacoes = "/actuator/metrics/matriculas.confirmacoes";
        var caminhoConflitos = "/actuator/metrics/matriculas.conflitos?tag=motivo:SEM_VAGAS";
        var caminhoHttp = "/actuator/metrics/http.server.requests?tag=method:POST&tag=status:409"
                + "&tag=uri:/api/v1/matriculas/%7Bid%7D/confirmacao";
        double confirmacoesAntes = medida(caminhoConfirmacoes, "COUNT");
        double conflitosAntes = medida(caminhoConflitos, "COUNT");
        double latenciaAntes = medida(caminhoHttp, "TOTAL_TIME");
        double requisicoesAntes = medida(caminhoHttp, "COUNT");

        long turma = id(cadastrarTurma(1));
        long primeira = criarMatricula(cadastrarAluno("Ana"), turma);
        long segunda = criarMatricula(cadastrarAluno("Bia"), turma);
        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            servico.confirmar(primeira);
            tx.setRollbackOnly();
        });
        assertThat(medida(caminhoConfirmacoes, "COUNT")).isEqualTo(confirmacoesAntes);

        confirmar(primeira);
        confirmar(primeira);
        problema(enviar(acao(segunda, "confirmacao")), 409, "SEM_VAGAS");

        assertThat(medida(caminhoConfirmacoes, "COUNT")).isEqualTo(confirmacoesAntes + 1);
        assertThat(medida(caminhoConflitos, "COUNT")).isEqualTo(conflitosAntes + 1);
        assertThat(medida(caminhoHttp, "COUNT")).isEqualTo(requisicoesAntes + 1);
        assertThat(medida(caminhoHttp, "TOTAL_TIME")).isGreaterThan(latenciaAntes);
    }

    @Test
    void paginaPorTurmaEmOrdemEstavelSemDuplicarNemTrazerOutrosEstados() throws Exception {
        long turma = id(cadastrarTurma(1));
        long primeira = criarMatricula(cadastrarAluno("Ana"), turma);
        long cancelada = criarMatricula(cadastrarAluno("Bia"), turma);
        cancelar(cancelada);
        long segunda = criarMatricula(cadastrarAluno("Caio"), turma);
        long terceira = criarMatricula(cadastrarAluno("Dani"), turma);
        var caminho = TURMAS + "/" + turma + "/matriculas?tamanho=2&status=PENDENTE&pagina=";

        var anterior = enviar(requisicao("GET", caminho + "0", null));
        var seguinte = enviar(requisicao("GET", caminho + "1", null));
        assertThat(json(anterior, 200)).extracting(MatriculasApiTest::id).containsExactly(primeira, segunda);
        assertThat(anterior.headers().firstValue("X-Tem-Proxima-Pagina")).contains("true");
        assertThat(json(seguinte, 200)).extracting(MatriculasApiTest::id).containsExactly(terceira);
        assertThat(seguinte.headers().firstValue("X-Tem-Proxima-Pagina")).contains("false");
        assertThat(buscar(caminho + "2")).isEmpty();
    }

    @Test
    void paginaPorAlunoERejeitaParametrosForaDoContrato() throws Exception {
        long aluno = cadastrarAluno("Ana");
        long turma = id(cadastrarTurma(1));
        long confirmada = criarMatricula(aluno, turma);
        confirmar(confirmada);
        long pendente = criarMatricula(aluno, id(cadastrarTurma(1)));
        var caminho = ALUNOS + "/" + aluno + "/matriculas";

        assertThat(buscar(caminho + "?tamanho=1&pagina=0")).extracting(MatriculasApiTest::id)
                .containsExactly(confirmada);
        assertThat(buscar(caminho + "?tamanho=1&pagina=1")).extracting(MatriculasApiTest::id)
                .containsExactly(pendente);
        assertThat(buscar(caminho + "?status=CONFIRMADA")).extracting(MatriculasApiTest::id)
                .containsExactly(confirmada);
        for (var invalido : List.of("status=INVALIDA", "pagina=-1", "pagina=100001", "tamanho=0", "tamanho=101")) {
            var resposta = problema(enviar(requisicao("GET", caminho + "?" + invalido, null)),
                    400, "ENTRADA_INVALIDA");
            assertThat(resposta.path("fieldErrors")).extracting(erro -> erro.path("field").asString())
                    .containsExactly(invalido.substring(0, invalido.indexOf('=')));
        }
    }

    @Test
    void validaEntradaEIdentificaRecursosAusentesSemConfundirListaVazia() throws Exception {
        long aluno = cadastrarAluno("Ana");
        long turma = id(cadastrarTurma(1));
        assertThat(buscar(ALUNOS + "/" + aluno + "/matriculas")).isEmpty();
        assertThat(buscar(TURMAS + "/" + turma + "/matriculas")).isEmpty();

        var invalido = problema(enviar(requisicao("POST", MATRICULAS, Map.of("alunoId", 0))),
                400, "ENTRADA_INVALIDA");
        assertThat(invalido.path("fieldErrors")).extracting(campo -> campo.path("field").asString())
                .containsExactlyInAnyOrder("alunoId", "turmaId");
        problema(enviar(acao(-1, "confirmacao")), 400, "ENTRADA_INVALIDA");
        problema(enviar(novaMatricula(INEXISTENTE, turma)), 404, "RECURSO_NAO_ENCONTRADO");
        problema(enviar(novaMatricula(aluno, INEXISTENTE)), 404, "RECURSO_NAO_ENCONTRADO");

        for (var caminho : List.of(MATRICULAS + "/" + INEXISTENTE, ALUNOS + "/" + INEXISTENTE + "/matriculas",
                TURMAS + "/" + INEXISTENTE + "/matriculas")) {
            problema(enviar(requisicao("GET", caminho, null)), 404, "RECURSO_NAO_ENCONTRADO");
        }
        for (var acao : List.of("confirmacao", "cancelamento")) {
            problema(enviar(acao(INEXISTENTE, acao)), 404, "RECURSO_NAO_ENCONTRADO");
        }
    }

    @Test
    void duasConfirmacoesDisputamAUltimaVaga() throws Exception {
        long turma = id(cadastrarTurma(1));
        long primeira = criarMatricula(cadastrarAluno("Ana"), turma);
        long segunda = criarMatricula(cadastrarAluno("Bia"), turma);

        var respostas = concorrer(turma, acao(primeira, "confirmacao"), acao(segunda, "confirmacao"));

        assertThat(respostas).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(200, 409);
        for (var resposta : respostas) {
            if (resposta.statusCode() == 409) {
                problema(resposta, 409, "SEM_VAGAS");
            } else {
                assertThat(json(resposta, 200).path("status").asString()).isEqualTo("CONFIRMADA");
            }
        }
        assertThat(List.of(estado(primeira), estado(segunda))).containsExactlyInAnyOrder("CONFIRMADA", "PENDENTE");
        assertThat(confirmadas(turma)).isEqualTo(1);
    }

    @Test
    void duasCriacoesParaOMesmoParPersistemUmaUnicaMatricula() throws Exception {
        long turma = id(cadastrarTurma(1));
        long aluno = cadastrarAluno("Ana");

        var respostas = concorrer(turma, novaMatricula(aluno, turma), novaMatricula(aluno, turma));

        assertThat(respostas).extracting(HttpResponse::statusCode).containsExactlyInAnyOrder(201, 409);
        var criada = respostas.stream().filter(resposta -> resposta.statusCode() == 201).findFirst().orElseThrow();
        var conflito = respostas.stream().filter(resposta -> resposta.statusCode() == 409).findFirst().orElseThrow();
        var matricula = json(criada, 201);
        problema(conflito, 409, "MATRICULA_DUPLICADA");
        assertThat(buscar(TURMAS + "/" + turma + "/matriculas")).containsExactly(matricula);
        assertThat(jdbc.queryForList("""
                select id from academico.matriculas where aluno_id = ? and turma_id = ?
                """, Long.class, aluno, turma)).containsExactly(id(matricula));
    }

    @Test
    void duasConfirmacoesDaMesmaMatriculaSoPersistemUmEventoDeConfirmacao() throws Exception {
        long turma = id(cadastrarTurma(1));
        long matricula = criarMatricula(cadastrarAluno("Ana"), turma);
        var confirmar = acao(matricula, "confirmacao");

        var respostas = concorrer(turma, confirmar, confirmar);

        var primeira = json(respostas.getFirst(), 200);
        assertThat(primeira.path("status").asString()).isEqualTo("CONFIRMADA");
        assertThat(json(respostas.getLast(), 200)).isEqualTo(primeira);
        assertThat(confirmadas(turma)).isEqualTo(1);
        assertThat(jdbc.queryForList("""
                select routing_key from academico.outbox_matriculas where payload ->> 'matriculaId' = ?
                """, String.class, Long.toString(matricula)))
                .containsExactlyInAnyOrder("matricula.criada.v1", "matricula.confirmada.v1");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void confirmacaoEReducaoConcurrentesNaoUltrapassamACapacidade(boolean reduzirPrimeiro) throws Exception {
        var turma = cadastrarTurma(2);
        confirmar(criarMatricula(cadastrarAluno("Ana"), id(turma)));
        long pendente = criarMatricula(cadastrarAluno("Bia"), id(turma));
        var reduzir = editarTurma(turma, "ABERTA");
        var confirmar = acao(pendente, "confirmacao");

        var respostas = reduzirPrimeiro ? concorrer(id(turma), reduzir, confirmar)
                : concorrer(id(turma), confirmar, reduzir);

        json(respostas.getFirst(), 200);
        problema(respostas.getLast(), 409, reduzirPrimeiro ? "SEM_VAGAS" : "CAPACIDADE_INSUFICIENTE");
        int esperada = reduzirPrimeiro ? 1 : 2;
        assertThat(jdbc.queryForObject("select capacidade from academico.turmas where id = ?",
                Integer.class, id(turma))).isEqualTo(esperada);
        assertThat(confirmadas(id(turma))).isEqualTo(esperada);
        assertThat(estado(pendente)).isEqualTo(reduzirPrimeiro ? "PENDENTE" : "CONFIRMADA");
    }

    @Test
    void confirmacaoLeAMatriculaAposEsperarPeloBloqueioDaTurma() throws Exception {
        long turma = id(cadastrarTurma(1));
        long pendente = criarMatricula(cadastrarAluno("Ana"), turma);

        var confirmacao = new TransactionTemplate(transactionManager).execute(tx -> {
            bloquearTurma(turma);
            var aguardando = iniciar(acao(pendente, "confirmacao"));
            aguardarBloqueados(1);
            assertThat(servico.cancelar(pendente).status()).isEqualTo(StatusMatricula.CANCELADA);
            return aguardando;
        });

        problema(aguardar(Objects.requireNonNull(confirmacao)), 409, "TRANSICAO_INVALIDA");
        assertThat(estado(pendente)).isEqualTo("CANCELADA");
    }

    @Test
    void rollbackDeConfirmacaoNaoReservaVaga() throws Exception {
        long turma = id(cadastrarTurma(1));
        long pendente = criarMatricula(cadastrarAluno("Ana"), turma);

        new TransactionTemplate(transactionManager).executeWithoutResult(tx -> {
            assertThat(servico.confirmar(pendente).status()).isEqualTo(StatusMatricula.CONFIRMADA);
            entityManager.flush();
            assertThat(confirmadas(turma)).isEqualTo(1);
            tx.setRollbackOnly();
        });

        assertThat(confirmadas(turma)).isZero();
        assertThat(estado(pendente)).isEqualTo("PENDENTE");
        confirmar(criarMatricula(cadastrarAluno("Bia"), turma));
        assertThat(confirmadas(turma)).isEqualTo(1);
    }

    @Test
    void openApiDescreveAsSeisOperacoesEConflitosDeMatricula() throws Exception {
        var spec = buscar("/v3/api-docs");
        var caminhos = spec.path("paths");
        var criacao = caminhos.path(MATRICULAS).path("post");
        var schemaJson = "/content/application~1json/schema/$ref";
        assertThat(criacao.at("/requestBody" + schemaJson).asString()).endsWith("/MatriculaEntrada");
        assertThat(criacao.at("/responses/201/headers/Location").isObject()).isTrue();
        assertThat(criacao.at("/responses/201" + schemaJson).asString()).endsWith("/MatriculaSaida");
        conflitoDocumentado(criacao, "Matricula duplicada", "MATRICULA_DUPLICADA");

        var detalhe = caminhos.path(MATRICULAS + "/{id}").path("get");
        var confirmacao = caminhos.path(MATRICULAS + "/{id}/confirmacao").path("post");
        var cancelamento = caminhos.path(MATRICULAS + "/{id}/cancelamento").path("post");
        for (var operacao : List.of(detalhe, confirmacao, cancelamento)) {
            assertThat(operacao.at("/responses/200" + schemaJson).asString()).endsWith("/MatriculaSaida");
            assertThat(operacao.at("/responses/404/content/application~1problem+json/schema/$ref").asString())
                    .endsWith("/ProblemaApi");
        }
        conflitoDocumentado(confirmacao, "Sem vagas", "SEM_VAGAS");
        conflitoDocumentado(confirmacao, "Turma fechada", "TURMA_FECHADA");
        conflitoDocumentado(confirmacao, "Matricula cancelada", "TRANSICAO_INVALIDA");
        for (var caminho : List.of(ALUNOS, TURMAS)) {
            var consulta = caminhos.path(caminho + "/{id}/matriculas").path("get");
            assertThat(consulta.at("/responses/200/content/application~1json/schema/items/$ref").asString())
                    .endsWith("/MatriculaSaida");
            assertThat(consulta.at("/responses/200/headers/X-Tem-Proxima-Pagina/schema/type").asString())
                    .isEqualTo("boolean");
            assertThat(consulta.path("parameters")).anySatisfy(p -> {
                assertThat(p.path("name").asString()).isEqualTo("tamanho");
                assertThat(p.at("/schema/maximum").asInt()).isEqualTo(100);
                assertThat(p.at("/schema/default").asInt()).isEqualTo(20);
            });
            assertThat(consulta.path("parameters")).extracting(p -> p.path("name").asString())
                    .contains("pagina", "status");
        }
        assertThat(spec.at("/components/schemas/MatriculaSaida/properties/status/enum"))
                .extracting(JsonNode::asString).containsExactlyInAnyOrder("PENDENTE", "CONFIRMADA", "CANCELADA");
    }

    private static void conflitoDocumentado(JsonNode operacao, String exemplo, String codigo) {
        var conteudo = operacao.at("/responses/409/content/application~1problem+json");
        assertThat(conteudo.at("/schema/$ref").asString()).endsWith("/ProblemaApi");
        assertThat(conteudo.path("examples").path(exemplo).at("/value/code").asString()).isEqualTo(codigo);
    }

    private List<HttpResponse<String>> concorrer(long turma, HttpRequest primeira, HttpRequest segunda)
            throws Exception {
        var respostas = Objects.requireNonNull(new TransactionTemplate(transactionManager).execute(tx -> {
            bloquearTurma(turma);
            var primeiraResposta = iniciar(primeira);
            aguardarBloqueados(1);
            var segundaResposta = iniciar(segunda);
            aguardarBloqueados(2);
            return List.of(primeiraResposta, segundaResposta);
        }));
        return List.of(aguardar(respostas.getFirst()), aguardar(respostas.getLast()));
    }

    private void bloquearTurma(long turma) {
        assertThat(jdbc.queryForObject("select id from academico.turmas where id = ? for update", Long.class, turma))
                .isEqualTo(turma);
    }

    private void aguardarBloqueados(int esperados) {
        EsperaTeste.ate(Duration.ofSeconds(5),
                "%d requisicoes aguardando a turma no PostgreSQL".formatted(esperados), () -> {
            // O segundo concorrente pode esperar pelo primeiro, que por sua vez espera por esta transacao.
            long bloqueados = Objects.requireNonNull(jdbc.queryForObject("""
                    with recursive espera(pid) as (
                        select pg_backend_pid()
                        union
                        select l.pid from pg_locks l
                        join espera e on e.pid = any (pg_blocking_pids(l.pid))
                        where not l.granted and l.pid is not null
                    )
                    select count(*) - 1 from espera
                    """, Long.class), "A contagem de bloqueios retornou nulo.");
            return bloqueados == esperados;
        });
    }

    private CompletableFuture<HttpResponse<String>> iniciar(HttpRequest requisicao) {
        return sessao.iniciar(requisicao);
    }

    private static HttpResponse<String> aguardar(CompletableFuture<HttpResponse<String>> resposta) throws Exception {
        return resposta.get(10, TimeUnit.SECONDS);
    }

    private long cadastrarAluno(String nome) throws Exception {
        return id(cadastrar(ALUNOS, Map.of("nome", nome, "email", nome + "@example.test")));
    }

    private JsonNode cadastrarTurma(int capacidade) throws Exception {
        long curso = id(cadastrar("/api/v1/cursos", Map.of("nome", "Engenharia")));
        long disciplina = id(cadastrar("/api/v1/disciplinas", Map.of("nome", "Algoritmos", "cursoId", curso)));
        return cadastrar(TURMAS, Map.of("codigo", "ALG-01", "disciplinaId", disciplina,
                "status", "ABERTA", "capacidade", capacidade));
    }

    private HttpRequest editarTurma(JsonNode turma, String status) {
        return requisicao("PUT", TURMAS + "/" + id(turma), Map.of("codigo", turma.path("codigo").asString(),
                "disciplinaId", turma.path("disciplinaId").asLong(), "capacidade", 1, "status", status));
    }

    private JsonNode cadastrar(String caminho, Map<String, ?> entrada) throws Exception {
        return json(enviar(requisicao("POST", caminho, entrada)), 201);
    }

    private long criarMatricula(long aluno, long turma) throws Exception {
        var resposta = enviar(novaMatricula(aluno, turma));
        var matricula = json(resposta, 201);
        long id = id(matricula);
        assertThat(resposta.headers().firstValue("Location")).contains(resposta.request().uri() + "/" + id);
        assertThat(matricula.path("alunoId").asLong()).isEqualTo(aluno);
        assertThat(matricula.path("turmaId").asLong()).isEqualTo(turma);
        assertThat(matricula.path("status").asString()).isEqualTo("PENDENTE");
        return id;
    }

    private HttpRequest novaMatricula(long aluno, long turma) {
        return requisicao("POST", MATRICULAS, Map.of("alunoId", aluno, "turmaId", turma));
    }

    private HttpRequest acao(long id, String acao) {
        return requisicao("POST", MATRICULAS + "/" + id + "/" + acao, null);
    }

    private JsonNode confirmar(long id) throws Exception {
        var matricula = json(enviar(acao(id, "confirmacao")), 200);
        assertThat(matricula.path("status").asString()).isEqualTo("CONFIRMADA");
        return matricula;
    }

    private JsonNode cancelar(long id) throws Exception {
        var matricula = json(enviar(acao(id, "cancelamento")), 200);
        assertThat(matricula.path("status").asString()).isEqualTo("CANCELADA");
        return matricula;
    }

    private long confirmadas(long turma) {
        return Objects.requireNonNull(jdbc.queryForObject("""
                select count(*) from academico.matriculas where turma_id = ? and status = 'CONFIRMADA'
                """, Long.class, turma), "A contagem de matriculas confirmadas retornou nulo.");
    }

    private String estado(long matricula) throws Exception {
        return buscarMatricula(matricula).path("status").asString();
    }

    private JsonNode buscarMatricula(long matricula) throws Exception {
        return buscar(MATRICULAS + "/" + matricula);
    }

    private JsonNode buscar(String caminho) throws Exception {
        return json(enviar(requisicao("GET", caminho, null)), 200);
    }

    private double medida(String caminho, String estatistica) throws Exception {
        var resposta = enviar(requisicao("GET", caminho, null));
        if (resposta.statusCode() == 404) {
            return 0;
        }
        for (var medida : json(resposta, 200).path("measurements")) {
            if (estatistica.equals(medida.path("statistic").asString())) {
                return medida.path("value").asDouble();
            }
        }
        throw new AssertionError("Estatistica ausente: " + estatistica + " em " + caminho);
    }

    private static long id(JsonNode cadastro) {
        return cadastro.path("id").asLong();
    }

    private JsonNode json(HttpResponse<String> resposta, int status) {
        assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(status);
        return jsonMapper.readTree(resposta.body());
    }

    private JsonNode problema(HttpResponse<String> resposta, int status, String codigo) {
        var problema = json(resposta, status);
        assertThat(resposta.headers().firstValue("Content-Type")).hasValueSatisfying(
                tipo -> assertThat(tipo).startsWith("application/problem+json"));
        assertThat(problema.path("status").asInt()).isEqualTo(status);
        assertThat(problema.path("instance").asString()).isEqualTo(resposta.request().uri().getPath());
        assertThat(problema.path("code").asString()).isEqualTo(codigo);
        assertThat(resposta.headers().firstValue("X-Correlation-ID"))
                .contains(problema.path("correlationId").asString());
        assertThat(problema.path("title").asString()).isNotBlank();
        assertThat(problema.path("detail").asString()).isNotBlank();
        assertThat(problema.path("fieldErrors").isArray()).isTrue();
        assertThat(resposta.body()).doesNotContain("\"trace\"", "\"exception\"", "org.hibernate", "org.postgresql");
        return problema;
    }

    private HttpRequest requisicao(String metodo, String caminho, Map<String, ?> corpo) {
        var requisicao = sessao.requisicao(caminho);
        var conteudo = HttpRequest.BodyPublishers.noBody();
        if (corpo != null) {
            requisicao.header("Content-Type", "application/json");
            conteudo = HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(corpo));
        }
        return requisicao.method(metodo, conteudo).build();
    }

    private HttpResponse<String> enviar(HttpRequest requisicao) throws IOException, InterruptedException {
        return sessao.enviar(requisicao);
    }
}
