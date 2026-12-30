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
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PostgresTestConfiguration.class)
@ActiveProfiles("sem-broker")
class MatriculasApplicationTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private JsonMapper jsonMapper;

    @LocalServerPort
    private int port;

    @Test
    void compoeOsDoisContextos() {
        assertThat(context.getBeansOfType(AcademicoConfiguration.class)).hasSize(1);
        assertThat(context.getBeansOfType(AuditoriaConfiguration.class)).hasSize(1);
    }

    @Test
    void respondeAoHealthComPostgresESemBroker() throws IOException, InterruptedException {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health"))
                .timeout(Duration.ofSeconds(10))
                .build();

        try (var http = HttpClient.newHttpClient()) {
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());

            assertThat(response.statusCode()).isEqualTo(HttpStatus.OK.value());
            assertThat(jsonMapper.readTree(response.body()).path("status").asString()).isEqualTo("UP");
        }
    }
}
