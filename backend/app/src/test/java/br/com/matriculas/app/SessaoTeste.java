package br.com.matriculas.app;

import java.io.IOException;
import java.net.CookieManager;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;

final class SessaoTeste implements AutoCloseable {

    static final String SENHA_GESTOR = UUID.randomUUID().toString();
    static final String SENHA_CONSULTA = UUID.randomUUID().toString();
    static final String SESSAO = "/api/v1/sessao";

    private final int porta;
    private final CookieManager cookies = new CookieManager();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .cookieHandler(cookies).build();

    SessaoTeste(int porta) {
        this.porta = porta;
    }

    static SessaoTeste gestor(int porta) throws IOException, InterruptedException {
        var sessao = new SessaoTeste(porta);
        try {
            var resposta = sessao.entrar("gestor", SENHA_GESTOR);
            assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(204);
            return sessao;
        } catch (IOException | InterruptedException | RuntimeException | AssertionError falha) {
            sessao.close();
            throw falha;
        }
    }

    HttpResponse<String> entrar(String usuario, String senha) throws IOException, InterruptedException {
        csrf();
        var dados = "usuario=" + URLEncoder.encode(usuario, StandardCharsets.UTF_8)
                + "&senha=" + URLEncoder.encode(senha, StandardCharsets.UTF_8);
        var resposta = enviar(requisicao(SESSAO + "/login")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(dados)).build());
        if (resposta.statusCode() == 204) {
            csrf();
        }
        return resposta;
    }

    private void csrf() throws IOException, InterruptedException {
        assertThat(enviar(semCsrf(SESSAO + "/csrf").GET().build()).statusCode()).isEqualTo(204);
    }

    HttpRequest.Builder semCsrf(String caminho) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                .timeout(Duration.ofSeconds(20));
    }

    HttpRequest.Builder requisicao(String caminho) {
        var req = semCsrf(caminho);
        cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("XSRF-TOKEN"))
                .findFirst().map(HttpCookie::getValue)
                .ifPresent(token -> req.header("X-XSRF-TOKEN", token));
        return req;
    }

    HttpResponse<String> enviar(HttpRequest req) throws IOException, InterruptedException {
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    CompletableFuture<HttpResponse<String>> iniciar(HttpRequest req) {
        return http.sendAsync(req, HttpResponse.BodyHandlers.ofString());
    }

    HttpClient http() {
        return http;
    }

    @Override
    public void close() {
        http.close();
    }
}
