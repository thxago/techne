package br.com.matriculas.app;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
@ActiveProfiles("sem-broker")
class SegurancaApiTest {

    private static final String CURSOS = "/api/v1/cursos";
    private static final String SESSAO = SessaoTeste.SESSAO;

    @Autowired
    private JsonMapper json;
    @LocalServerPort
    private int porta;

    @Test
    void rejeitaLeituraEEscritaAnonimasESenhaIncorreta() throws Exception {
        try (var cliente = new SessaoTeste(porta)) {
            problema(cliente.enviar(cliente.semCsrf(CURSOS).GET().build()), 401, "AUTENTICACAO_NECESSARIA");
            problema(cliente.enviar(criarCurso(cliente.semCsrf(CURSOS))), 401, "AUTENTICACAO_NECESSARIA");
            problema(cliente.entrar("gestor", "senha-incorreta"), 401, "CREDENCIAIS_INVALIDAS");
        }
    }

    @Test
    void consultaPodeLerMasNaoEscreverESairInvalidaASessao() throws Exception {
        try (var cliente = new SessaoTeste(porta)) {
            assertThat(cliente.entrar("consulta", SessaoTeste.SENHA_CONSULTA).statusCode()).isEqualTo(204);
            var sessao = cliente.enviar(cliente.requisicao(SESSAO).GET().build());
            assertThat(sessao.statusCode()).isEqualTo(200);
            assertThat(json.readTree(sessao.body()).path("papel").asString()).isEqualTo("CONSULTA");
            assertThat(cliente.enviar(cliente.requisicao(CURSOS).GET().build()).statusCode()).isEqualTo(200);
            problema(cliente.enviar(criarCurso(cliente.requisicao(CURSOS))), 403, "ACESSO_NEGADO");
            var sair = cliente.enviar(cliente.requisicao(SESSAO + "/logout")
                    .POST(HttpRequest.BodyPublishers.noBody()).build());
            assertThat(sair.statusCode()).isEqualTo(204);
            problema(cliente.enviar(cliente.semCsrf(CURSOS).GET().build()), 401, "AUTENTICACAO_NECESSARIA");
        }
    }

    @Test
    void gestorEscreveSomenteComTokenCsrf() throws Exception {
        try (var cliente = SessaoTeste.gestor(porta)) {
            problema(cliente.enviar(criarCurso(cliente.semCsrf(CURSOS))), 403, "ACESSO_NEGADO");
            var criado = cliente.enviar(criarCurso(cliente.requisicao(CURSOS)));
            assertThat(criado.statusCode()).as(criado.body()).isEqualTo(201);
            assertThat(json.readTree(criado.body()).path("nome").asString()).isEqualTo("Curso de avaliacao");
        }
    }

    private static HttpRequest criarCurso(HttpRequest.Builder req) {
        return req.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"nome\":\"Curso de avaliacao\"}")).build();
    }

    private void problema(HttpResponse<String> resposta, int status, String codigo) {
        assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(status);
        assertThat(resposta.headers().firstValue("Content-Type")).hasValueSatisfying(
                tipo -> assertThat(tipo).startsWith("application/problem+json"));
        var corpo = json.readTree(resposta.body());
        assertThat(corpo.path("code").asString()).isEqualTo(codigo);
        assertThat(resposta.headers().firstValue("X-Correlation-ID")).contains(corpo.path("correlationId").asString());
    }
}
