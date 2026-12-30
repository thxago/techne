package br.com.matriculas.app;

import br.com.matriculas.academico.AcademicoConfiguration;
import br.com.matriculas.auditoria.AuditoriaConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
@ActiveProfiles("sem-broker")
class MatriculasApplicationTest {

    private static final String CORRELACAO = "X-Correlation-ID";

    @Autowired
    private ApplicationContext context;

    @Autowired
    private JsonMapper jsonMapper;

    @Autowired
    private PostgreSQLContainer postgres;

    @Autowired
    private JdbcTemplate jdbc;

    @LocalServerPort
    private int port;

    @Test
    void compoeOsDoisContextos() {
        assertThat(context.getBeansOfType(AcademicoConfiguration.class)).hasSize(1);
        assertThat(context.getBeansOfType(AuditoriaConfiguration.class)).hasSize(1);
    }

    @Test
    void aplicaMigracoesVersionadasNosDoisEsquemas() {
        assertThat(jdbc.queryForList("""
                select version from academico.flyway_schema_history where success and version is not null
                """, String.class)).contains("1", "2", "3");
        assertThat(jdbc.queryForList("""
                select version from auditoria.flyway_schema_history where success and version is not null
                """, String.class)).contains("1");
    }

    @Test
    void prontidaoDependeDoPostgresSemAfetarALiveness() throws Exception {
        try (var http = HttpClient.newHttpClient()) {
            assertThat(health(http, "", 200).path("status").asString()).isEqualTo("UP");
            assertThat(health(http, "/liveness", 200).path("status").asString()).isEqualTo("UP");
            assertThat(health(http, "/readiness", 200).at("/components/db/status").asString()).isEqualTo("UP");

            var docker = postgres.getDockerClient();
            var containerId = postgres.getContainerId();
            docker.pauseContainerCmd(containerId).exec();
            try {
                assertThat(health(http, "/liveness", 200).path("status").asString()).isEqualTo("UP");
                assertThat(health(http, "/readiness", 503).at("/components/db/status").asString()).isEqualTo("DOWN");
            } finally {
                docker.unpauseContainerCmd(containerId).exec();
            }
            assertThat(health(http, "/readiness", 200).at("/components/db/status").asString()).isEqualTo("UP");
        }
    }

    @Test
    void geraCorrelacaoParaCabecalhoAusenteInvalidoOuRepetido() throws Exception {
        var gerados = new HashSet<String>();
        try (var sessao = SessaoTeste.gestor(port)) {
            for (var valores : List.of(List.<String>of(), List.of("id invalido"), List.of("x".repeat(129)),
                    List.of("primeiro", "segundo"))) {
                var requisicao = sessao.requisicao("/api/v1/matriculas/0");
                valores.forEach(valor -> requisicao.header(CORRELACAO, valor));
                var resposta = sessao.enviar(requisicao.build());
                assertThat(resposta.statusCode()).isEqualTo(HttpStatus.BAD_REQUEST.value());
                var id = resposta.headers().firstValue(CORRELACAO).orElseThrow();
                assertThat(UUID.fromString(id).toString()).isEqualTo(id);
                assertThat(gerados.add(id)).isTrue();
                assertThat(jsonMapper.readTree(resposta.body()).path("correlationId").asString()).isEqualTo(id);
            }
        }
    }

    private JsonNode health(HttpClient http, String grupo, int status) throws IOException, InterruptedException {
        var resposta = enviar(http, requisicao("/actuator/health" + grupo).build());
        assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(status);
        return jsonMapper.readTree(resposta.body());
    }

    private HttpRequest.Builder requisicao(String caminho) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + caminho))
                .timeout(Duration.ofSeconds(10));
    }

    private static HttpResponse<String> enviar(HttpClient http, HttpRequest requisicao)
            throws IOException, InterruptedException {
        return http.send(requisicao, HttpResponse.BodyHandlers.ofString());
    }
}
