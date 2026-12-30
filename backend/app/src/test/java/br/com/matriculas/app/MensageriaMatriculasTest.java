package br.com.matriculas.app;

import br.com.matriculas.academico.application.AlunoService;
import br.com.matriculas.academico.application.CursoService;
import br.com.matriculas.academico.application.DisciplinaService;
import br.com.matriculas.academico.application.MatriculaService;
import br.com.matriculas.academico.application.TurmaService;
import br.com.matriculas.academico.domain.StatusTurma;
import br.com.matriculas.academico.dto.AlunoDto;
import br.com.matriculas.academico.dto.CursoDto;
import br.com.matriculas.academico.dto.DisciplinaDto;
import br.com.matriculas.academico.dto.MatriculaDto;
import br.com.matriculas.academico.dto.TurmaDto;
import com.rabbitmq.client.Channel;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.ReadWriteSpan;
import io.opentelemetry.sdk.trace.ReadableSpan;
import io.opentelemetry.sdk.trace.SpanProcessor;
import io.opentelemetry.sdk.trace.data.SpanData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer;
import org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry;
import org.springframework.amqp.rabbit.support.DefaultMessagePropertiesConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"matriculas.outbox.intervalo=100ms", "management.tracing.export.enabled=true",
                "management.tracing.export.otlp.enabled=false", "management.tracing.sampling.probability=1.0"})
@Import({PostgresTestConfiguration.class, MensageriaMatriculasTest.RabbitConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class MensageriaMatriculasTest {

    private static final String EXCHANGE = "matriculas.eventos";
    private static final String FILA = "auditoria.matriculas.v1";
    private static final String DLQ = "auditoria.matriculas.dlq";
    private static final String CRIACAO = "matricula.criada.v1";
    private static final String CORRELACAO = "X-Correlation-ID";
    private static final String FALHAS = "/actuator/metrics/matriculas.mensageria.falhas";
    private static final String PENDENTES = "/actuator/metrics/matriculas.outbox.pendentes";

    @Autowired
    private RabbitMQContainer broker;
    @Autowired
    private RabbitTemplate rabbit;
    @Autowired
    private AmqpAdmin admin;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private JsonMapper json;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private AlunoService alunos;
    @Autowired
    private CursoService cursos;
    @Autowired
    private DisciplinaService disciplinas;
    @Autowired
    private TurmaService turmas;
    @Autowired
    private MatriculaService matriculas;
    @Autowired
    private CapturaDeSpans tracing;
    @LocalServerPort
    private int port;

    @Test
    void publicaOsTresEventosPersistentesERegistraCadaTransicaoUmaVez(CapturedOutput saida) throws Exception {
        var sonda = observarPublicacoes();
        var correlationId = "matricula-" + UUID.randomUUID();
        try (var sessao = SessaoTeste.gestor(port)) {
            var resposta = criarPelaApi(sessao, cadastrarVinculos(), correlationId);
            assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(201);
            assertThat(resposta.headers().firstValue(CORRELACAO)).contains(correlationId);
            long matriculaId = json.readTree(resposta.body()).path("id").asLong();
            String matricula = "/api/v1/matriculas/" + matriculaId;
            for (var acao : new String[]{"confirmacao", "confirmacao", "cancelamento", "cancelamento"}) {
                var requisicao = sessao.requisicao(matricula + "/" + acao).header(CORRELACAO, correlationId)
                        .POST(HttpRequest.BodyPublishers.noBody()).build();
                assertThat(sessao.enviar(requisicao).statusCode()).isEqualTo(200);
            }

            var tipos = new ArrayList<String>();
            var ids = new ArrayList<String>();
            for (int i = 0; i < 3; i++) {
                var recebido = receber(sonda);
                var evento = json.readTree(recebido.getBody());
                var tipo = evento.path("eventType").asString();
                var propriedades = recebido.getMessageProperties();
                assertThat(evento.path("matriculaId").asLong()).isEqualTo(matriculaId);
                assertThat(evento.path("alunoId").asLong()).isPositive();
                assertThat(evento.path("turmaId").asLong()).isPositive();
                assertThat(evento.path("version").asInt()).isEqualTo(1);
                var instante = evento.path("occurredAt").asString();
                assertThat(instante).endsWith("Z");
                assertThat(Instant.parse(instante)).isBeforeOrEqualTo(Instant.now());
                assertThat(propriedades.getMessageId()).isEqualTo(evento.path("eventId").asString());
                assertThat(propriedades.getCorrelationId()).isEqualTo(correlationId);
                assertThat(evento.path("correlationId").asString()).isEqualTo(propriedades.getCorrelationId());
                assertThat(propriedades.getReceivedDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
                assertThat(propriedades.getContentType()).isEqualTo(MessageProperties.CONTENT_TYPE_JSON);
                assertThat(evento.size()).isEqualTo(9);
                var sufixo = switch (tipo) {
                    case "MatriculaCriada" -> "criada.v1";
                    case "MatriculaConfirmada" -> "confirmada.v1";
                    case "MatriculaCancelada" -> "cancelada.v1";
                    default -> throw new AssertionError(tipo);
                };
                assertThat(propriedades.getReceivedRoutingKey()).isEqualTo("matricula." + sufixo);
                tipos.add(tipo);
                ids.add(propriedades.getMessageId());
            }
            assertThat(tipos).containsExactlyInAnyOrder("MatriculaCriada", "MatriculaConfirmada", "MatriculaCancelada");
            aguardar("publicacoes e historico completos", () -> totalHistorico(matriculaId) == 3
                    && totalOutbox(matriculaId, true) == 3);
            assertThat(totalOutbox(matriculaId, false)).isEqualTo(3);
            assertThat(jdbc.queryForList("""
                    select status from auditoria.eventos_matricula where matricula_id = ?
                    """, String.class, matriculaId)).containsExactlyInAnyOrder("PENDENTE", "CONFIRMADA", "CANCELADA");
            assertThat(jdbc.queryForList("""
                    select correlation_id from academico.outbox_matriculas where payload ->> 'matriculaId' = ?
                    """, String.class, Long.toString(matriculaId))).containsOnly(correlationId);
            assertThat(jdbc.queryForList("""
                    select correlation_id from auditoria.eventos_matricula where matricula_id = ?
                    """, String.class, matriculaId)).containsOnly(correlationId);
            aguardar("logs de todas as transicoes", () -> ids.stream().allMatch(id ->
                    temLog(saida, id)));
            for (var id : ids) {
                verificarLog(saida, "Mudanca de matricula persistida na outbox", "academico", correlationId, id);
                verificarLog(saida, "Publicacao da outbox confirmada pelo broker", "academico", correlationId, id);
                verificarLog(saida, "Entrega de matricula processada pela auditoria", "auditoria", correlationId, id);
            }
            verificarLog(saida, "Requisicao da API concluida", "app", correlationId, null);
            assertThat(saida.getAll()).doesNotContain("ana@example.test", "\"alunoId\"", "\"payload\"");
            assertThat(rabbit.receive(sonda, 300)).isNull();
        } finally {
            admin.deleteQueue(sonda);
        }
    }

    @Test
    void ligaHttpPublicacaoEConsumoNoMesmoTraceSemDadosDaRequisicao() throws Exception {
        var traceId = UUID.randomUUID().toString().replace("-", "");
        var paiExterno = "1234567890abcdef";
        var vinculos = cadastrarVinculos();
        try (var sessao = SessaoTeste.gestor(port)) {
            var resposta = sessao.enviar(sessao.requisicao("/api/v1/matriculas?ignorado=ana%40example.test")
                    .header("traceparent", "00-" + traceId + "-" + paiExterno + "-01")
                    .header("baggage", "email=ana%40example.test")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(vinculos))).build());
            assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(201);
            long id = json.readTree(resposta.body()).path("id").asLong();
            aguardar("trilha e historico auditado", () -> tracing.doTrace(traceId).size() >= 3
                    && totalHistorico(id) == 1);

            var trilha = tracing.doTrace(traceId);
            var http = trilha.stream().filter(span -> span.getKind() == SpanKind.SERVER).findFirst().orElseThrow();
            var envio = trilha.stream().filter(span -> span.getName().equals("matriculas.publicar"))
                    .findFirst().orElseThrow();
            var consumo = trilha.stream().filter(span -> span.getName().equals("matriculas.consumir"))
                    .findFirst().orElseThrow();
            assertThat(http.getParentSpanId()).isEqualTo(paiExterno);
            assertThat(envio.getKind()).isEqualTo(SpanKind.PRODUCER);
            assertThat(envio.getParentSpanId()).isEqualTo(http.getSpanId());
            assertThat(consumo.getKind()).isEqualTo(SpanKind.CONSUMER);
            assertThat(consumo.getParentSpanId()).isEqualTo(envio.getSpanId());
            assertThat(jdbc.queryForObject("""
                    select traceparent from academico.outbox_matriculas where payload ->> 'matriculaId' = ?
                    """, String.class, Long.toString(id))).isEqualTo("00-" + traceId + "-" + http.getSpanId() + "-01");
            assertThat(trilha).allSatisfy(span -> {
                assertThat(span.getName()).doesNotContain("ignorado", "ana");
                assertThat(span.getAttributes().toString())
                        .doesNotContain("example.test", "ignorado", "http.url", "cookie", "baggage", "alunoId");
            });
        }
    }

    @Test
    void rollbackNaoDeixaMatriculaOuEventoVisivelAoDespachante() {
        var vinculos = cadastrarVinculos();
        var sonda = observarPublicacoes();
        try {
            long id = Objects.requireNonNull(new TransactionTemplate(transactionManager).execute(tx -> {
                long matriculaId = matriculas.criar(vinculos).id();
                assertThat(totalOutbox(matriculaId, false)).isEqualTo(1);
                assertThat(rabbit.receive(sonda, 350)).isNull();
                tx.setRollbackOnly();
                return matriculaId;
            }));

            assertThat(contar("select count(*) from academico.matriculas where id = ?", id)).isZero();
            assertThat(totalOutbox(id, false)).isZero();
            assertThat(totalHistorico(id)).isZero();
            assertThat(rabbit.receive(sonda, 350)).isNull();
        } finally {
            admin.deleteQueue(sonda);
        }
    }

    @Test
    void historicoAceitaEventoTardioSemConsultarAcademicoEIgnoraReentregaDoBroker(
            CapturedOutput saida, ApplicationContext contexto) throws Exception {
        long matriculaId = Long.MAX_VALUE;
        var tardio = evento(matriculaId, "MatriculaCriada", "PENDENTE");
        tardio.put("occurredAt", Instant.now().minusSeconds(10).toString());
        var cancelamento = evento(matriculaId, "MatriculaCancelada", "CANCELADA");
        var id = eventId(cancelamento);

        publicar("matricula.cancelada.v1", cancelamento);
        aguardar("cancelamento recebido primeiro", () -> totalHistorico(matriculaId) == 1);
        var registro = contexto.getBeanProvider(RabbitListenerEndpointRegistry.class).getObject();
        var consumidor = registro.getListenerContainers().stream()
                .filter(AbstractMessageListenerContainer.class::isInstance)
                .map(AbstractMessageListenerContainer.class::cast)
                .filter(listener -> List.of(listener.getQueueNames()).contains(FILA))
                .findFirst().orElseThrow();
        consumidor.stop();
        try {
            publicar("matricula.cancelada.v1", cancelamento);
            rabbit.execute(canal -> {
                reenfileirarEntrega(canal, id, false);
                reenfileirarEntrega(canal, id, true);
                return null;
            });
        } finally {
            consumidor.start();
        }
        publicar(CRIACAO, tardio);

        aguardar("reentrega reconhecida como duplicata", () -> saida.getAll().lines()
                .filter(linha -> linha.startsWith("{") && linha.contains(id.toString())
                        && linha.contains("Entrega de matricula processada pela auditoria"))
                .map(json::readTree).anyMatch(log -> log.path("duplicado").asBoolean()));
        aguardar("evento tardio gravado", () -> auditado(eventId(tardio)));
        assertThat(jdbc.queryForList("""
                select status from auditoria.eventos_matricula where matricula_id = ? order by ocorrido_em
                """, String.class, matriculaId)).containsExactly("PENDENTE", "CANCELADA");
        assertThat(contar("select count(*) from academico.matriculas where id = ?", matriculaId)).isZero();
    }

    private static void reenfileirarEntrega(Channel canal, UUID id, boolean reentregue) throws IOException {
        var entrega = Objects.requireNonNull(canal.basicGet(FILA, false), "Entrega esperada na fila de auditoria");
        try {
            assertThat(entrega.getProps().getMessageId()).isEqualTo(id.toString());
            assertThat(entrega.getEnvelope().isRedeliver()).isEqualTo(reentregue);
        } finally {
            canal.basicNack(entrega.getEnvelope().getDeliveryTag(), false, true);
        }
    }

    @Test
    void apiPersisteComBrokerIndisponivelEEntregaAposRestabelecer() throws Exception {
        var vinculos = cadastrarVinculos();
        try (var sessao = SessaoTeste.gestor(port)) {
            var http = sessao.http();
            double falhasAntes = medida(http, FALHAS + "?tag=etapa:publicacao", "COUNT");
            double pendentesAntes = medida(http, PENDENTES, "VALUE");
            long matriculaId;
            assertThat(buscar(http, "/actuator/health", 200).at("/components/rabbit/status").asString()).isEqualTo("UP");
            comandoRabbit("stop_app");
            try {
                var diagnostico = buscar(http, "/actuator/health", 503);
                assertThat(diagnostico.at("/components/rabbit/status").asString()).isEqualTo("DOWN");
                assertThat(diagnostico.at("/components/db/status").asString()).isEqualTo("UP");
                assertThat(diagnostico.at("/components/rabbit/details").isMissingNode()).isTrue();
                assertThat(buscar(http, "/actuator/health/liveness", 200).path("status").asString()).isEqualTo("UP");
                assertThat(buscar(http, "/actuator/health/readiness", 200).path("status").asString()).isEqualTo("UP");

                var resposta = criarPelaApi(sessao, vinculos, "queda-teste-" + UUID.randomUUID());
                assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(201);
                matriculaId = json.readTree(resposta.body()).path("id").asLong();
                aguardar("falha por broker indisponivel", () -> erroPendente(matriculaId, "FALHA_ENVIO")
                        || erroPendente(matriculaId, "NACK") || erroPendente(matriculaId, "CONFIRMACAO_EXPIRADA"));
                assertThat(totalOutbox(matriculaId, true)).isZero();
                assertThat(totalHistorico(matriculaId)).isZero();
                assertThat(medida(http, FALHAS + "?tag=etapa:publicacao", "COUNT")).isGreaterThan(falhasAntes);
                assertThat(medida(http, PENDENTES, "VALUE")).isEqualTo(pendentesAntes + 1);
            } finally {
                comandoRabbit("start_app");
            }

            aguardar("publicacao e consumo apos religar o RabbitMQ", () -> totalOutbox(matriculaId, true) == 1
                    && totalHistorico(matriculaId) == 1);
            assertThat(medida(http, PENDENTES, "VALUE")).isEqualTo(pendentesAntes);
        }
    }

    @Test
    void retornoPorFaltaDeRotaNaoMarcaEnvioEPermiteReprocessarOMesmoId() {
        var vinculo = BindingBuilder.bind(new Queue(FILA)).to(new TopicExchange(EXCHANGE)).with(CRIACAO);
        UUID eventId;
        admin.removeBinding(vinculo);
        try {
            long id = matriculas.criar(cadastrarVinculos()).id();
            aguardar("retorno do broker sem rota", () -> erroPendente(id, "NAO_ROTEADA"));
            assertThat(totalOutbox(id, true)).isZero();
            assertThat(totalHistorico(id)).isZero();
            eventId = Objects.requireNonNull(jdbc.queryForObject("""
                    select event_id from academico.outbox_matriculas where payload ->> 'matriculaId' = ?
                    """, UUID.class, Long.toString(id)));
            jdbc.update("""
                    update academico.outbox_matriculas set proxima_tentativa_em = clock_timestamp() + interval '1 hour'
                    where event_id = ?
                    """, eventId);
        } finally {
            admin.declareBinding(vinculo);
        }

        assertThat(jdbc.update("""
                update academico.outbox_matriculas set proxima_tentativa_em = clock_timestamp()
                where event_id = ? and enviado_em is null
                """, eventId)).isEqualTo(1);
        aguardar("mesmo eventId entregue ao restaurar a rota", () -> auditado(eventId)
                && contar("select count(*) from academico.outbox_matriculas where event_id = ? and enviado_em is not null",
                eventId) == 1);
        assertThat(jdbc.queryForObject("select tentativas from academico.outbox_matriculas where event_id = ?",
                Integer.class, eventId)).isGreaterThanOrEqualTo(2);
    }

    @ParameterizedTest
    @EnumSource(MotivoEventoInvalido.class)
    void mensagemInvalidaVaiUmaVezParaDlq(MotivoEventoInvalido motivo, CapturedOutput saida) throws Exception {
        var invalido = evento(Long.MAX_VALUE - 1, "MatriculaCriada", "PENDENTE");
        var corpo = switch (motivo) {
            case VERSAO_DESCONHECIDA -> json.writeValueAsBytes(invalido.put("version", 2));
            case JSON_MALFORMADO -> "{\"payload\":\"nao-logar@example.test\"".getBytes(StandardCharsets.UTF_8);
            case DATA_INVALIDA -> json.writeValueAsBytes(invalido.put("occurredAt", "2026-02-30T00:00:00Z"));
            case OFFSET_SEM_Z -> json.writeValueAsBytes(invalido.put("occurredAt", "2026-12-30T00:00:00+00:00"));
        };

        var id = eventId(invalido).toString();
        var correlationId = invalido.path("correlationId").asString();
        var metrica = FALHAS + "?tag=etapa:consumo&tag=motivo:EVENTO_INVALIDO";
        try (var http = HttpClient.newHttpClient()) {
            double antes = medida(http, metrica, "COUNT");
            publicar(CRIACAO, mensagem(corpo, id, correlationId));

            var rejeitado = receber(DLQ);
            assertThat(rejeitado.getBody()).isEqualTo(corpo);
            verificarUmaRejeicao(rejeitado.getMessageProperties());
            assertThat(auditado(eventId(invalido))).isFalse();
            assertThat(medida(http, metrica, "COUNT")).isEqualTo(antes + 1);
            verificarLog(saida, "Entrega de matricula rejeitada para DLQ", "auditoria", correlationId, id);
            assertThat(saida.getAll()).doesNotContain("nao-logar@example.test");
            assertThat(rabbit.receive(DLQ, 400)).isNull();
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 10})
    void retryDeCommitEReprocessamentoDaDlqPreservamOEvento(int numeroDeFalhas) throws Exception {
        var evento = evento(Long.MAX_VALUE - 2, "MatriculaCriada", "PENDENTE");
        var id = eventId(evento);
        prepararFalhaDeCommit(id, numeroDeFalhas);
        try {
            publicar(CRIACAO, evento);
            if (numeroDeFalhas > 2) {
                aguardar("DLQ apos esgotar as tentativas", () -> {
                    var fila = admin.getQueueInfo(DLQ);
                    return fila != null && fila.getMessageCount() == 1;
                });
                assertThat(auditado(id)).isFalse();
            } else {
                aguardar("commit apos duas falhas transitorias", () -> auditado(id));
            }
            assertThat(jdbc.queryForObject("select last_value from auditoria.teste_tentativas", Long.class))
                    .isEqualTo(3L);
        } finally {
            jdbc.execute("drop trigger teste_falha_commit on auditoria.eventos_matricula");
            jdbc.execute("drop function auditoria.teste_falha_commit()");
            jdbc.execute("drop sequence auditoria.teste_tentativas");
        }

        if (numeroDeFalhas > 2) {
            reprocessarDlq(evento, id);
            assertThat(rabbit.receive(DLQ, 400)).isNull();
        }
    }

    private void reprocessarDlq(ObjectNode evento, UUID id) {
        rabbit.execute(canal -> {
            var original = Objects.requireNonNull(canal.basicGet(DLQ, false));
            long tag = original.getEnvelope().getDeliveryTag();
            try {
                var propriedades = new DefaultMessagePropertiesConverter().toMessageProperties(
                        original.getProps(), original.getEnvelope(), StandardCharsets.UTF_8.name());
                verificarUmaRejeicao(propriedades);
                assertThat(propriedades.getMessageId()).isEqualTo(id.toString());
                assertThat(json.readTree(original.getBody())).isEqualTo(evento);
                publicar(CRIACAO, mensagem(original.getBody(), propriedades.getMessageId(),
                        propriedades.getCorrelationId()));
                aguardar("republicacao da DLQ mantendo a identidade", () -> auditado(id));
            } catch (Exception | AssertionError erro) {
                canal.basicNack(tag, false, true);
                throw erro;
            }
            canal.basicAck(tag, false);
            return null;
        });
    }

    private void prepararFalhaDeCommit(UUID id, int numeroDeFalhas) {
        jdbc.execute("create sequence auditoria.teste_tentativas");
        jdbc.execute("""
                create function auditoria.teste_falha_commit() returns trigger language plpgsql as $$
                begin
                    if new.event_id = '%s' then
                        if nextval('auditoria.teste_tentativas') <= %s then
                            raise exception using errcode = '40001', message = 'Falha transitoria de teste';
                        end if;
                    end if;
                    return new;
                end
                $$
                """.formatted(id, numeroDeFalhas));
        jdbc.execute("""
                create constraint trigger teste_falha_commit after insert on auditoria.eventos_matricula
                deferrable initially deferred for each row execute function auditoria.teste_falha_commit()
                """);
    }

    private void comandoRabbit(String comando) throws Exception {
        var executado = broker.execInContainer("rabbitmqctl", comando);
        assertThat(executado.getExitCode()).as(executado.getStderr()).isZero();
    }

    private HttpResponse<String> criarPelaApi(SessaoTeste sessao, MatriculaDto.Entrada entrada, String correlationId)
            throws IOException, InterruptedException {
        return sessao.enviar(sessao.requisicao("/api/v1/matriculas").header("Content-Type", "application/json")
                .header(CORRELACAO, correlationId)
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(entrada))).build());
    }

    private HttpRequest.Builder requisicao(String caminho) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + caminho))
                .timeout(Duration.ofSeconds(10));
    }

    private static HttpResponse<String> enviar(HttpClient http, HttpRequest requisicao)
            throws IOException, InterruptedException {
        return http.send(requisicao, HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode buscar(HttpClient http, String caminho, int status) throws IOException, InterruptedException {
        var resposta = enviar(http, requisicao(caminho).build());
        assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(status);
        return json.readTree(resposta.body());
    }

    private double medida(HttpClient http, String caminho, String estatistica) throws IOException, InterruptedException {
        var resposta = enviar(http, requisicao(caminho).build());
        if (resposta.statusCode() == 404) {
            return 0;
        }
        assertThat(resposta.statusCode()).as(resposta.body()).isEqualTo(200);
        for (var medida : json.readTree(resposta.body()).path("measurements")) {
            if (estatistica.equals(medida.path("statistic").asString())) {
                return medida.path("value").asDouble();
            }
        }
        throw new AssertionError("Estatistica ausente: " + estatistica + " em " + caminho);
    }

    private static boolean temLog(CapturedOutput saida, String id) {
        return saida.getAll().lines().anyMatch(linha -> linha.contains("Entrega de matricula processada pela auditoria") && linha.contains(id));
    }

    private void verificarLog(CapturedOutput saida, String mensagem, String modulo, String correlationId,
                              String eventId) {
        var log = saida.getAll().lines()
                .filter(linha -> linha.startsWith("{") && linha.contains(mensagem) && linha.contains(correlationId)
                        && (eventId == null || linha.contains(eventId)))
                .map(json::readTree).findFirst().orElseThrow(() -> new AssertionError("Log ausente: " + mensagem));
        assertThat(log.path("@timestamp").asString()).isNotBlank();
        assertThat(log.path("level").asString()).isIn("INFO", "WARN");
        assertThat(log.path("module").asString()).isEqualTo(modulo);
        assertThat(log.path("correlationId").asString()).isEqualTo(correlationId);
        if (eventId == null) {
            assertThat(log.has("eventId")).isFalse();
        } else {
            assertThat(log.path("eventId").asString()).isEqualTo(eventId);
        }
    }

    private MatriculaDto.Entrada cadastrarVinculos() {
        long curso = cursos.cadastrar(new CursoDto.Entrada("Engenharia")).id();
        long disciplina = disciplinas.cadastrar(new DisciplinaDto.Entrada("Algoritmos", curso)).id();
        long turma = turmas.cadastrar(new TurmaDto.Entrada("ALG-01", disciplina, 1, StatusTurma.ABERTA)).id();
        long aluno = alunos.cadastrar(new AlunoDto.Entrada("Ana", "ana@example.test")).id();
        return new MatriculaDto.Entrada(aluno, turma);
    }

    private String observarPublicacoes() {
        var fila = QueueBuilder.durable("teste.eventos." + UUID.randomUUID()).build();
        admin.declareQueue(fila);
        admin.declareBinding(BindingBuilder.bind(fila).to(new TopicExchange(EXCHANGE)).with("matricula.*.v1"));
        return fila.getName();
    }

    private Message receber(String fila) {
        var mensagem = rabbit.receive(fila, 15_000);
        assertThat(mensagem).as("Mensagem esperada em %s", fila).isNotNull();
        return Objects.requireNonNull(mensagem);
    }

    private static void verificarUmaRejeicao(MessageProperties propriedades) {
        var motivos = propriedades.getXDeathHeader();
        assertThat(motivos).singleElement().satisfies(motivo -> {
            assertThat(motivo.get("reason")).isEqualTo("rejected");
            assertThat(motivo.get("count")).isEqualTo(1L);
        });
    }

    private ObjectNode evento(long matriculaId, String tipo, String status) {
        return json.createObjectNode().put("eventId", UUID.randomUUID().toString()).put("eventType", tipo)
                .put("version", 1).put("occurredAt", Instant.now().toString()).put("matriculaId", matriculaId)
                .put("alunoId", matriculaId).put("turmaId", matriculaId).put("status", status)
                .put("correlationId", "teste-reenvio");
    }

    private static UUID eventId(JsonNode evento) {
        return UUID.fromString(evento.path("eventId").asString());
    }

    private void publicar(String rota, JsonNode evento) throws Exception {
        publicar(rota, mensagem(json.writeValueAsBytes(evento), eventId(evento).toString(),
                evento.path("correlationId").asString()));
    }

    private static Message mensagem(byte[] corpo, String messageId, String correlationId) {
        return MessageBuilder.withBody(corpo)
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(messageId)
                .setCorrelationId(correlationId)
                .build();
    }

    private void publicar(String rota, Message mensagem) throws Exception {
        var correlacao = new CorrelationData();
        rabbit.send(EXCHANGE, rota, mensagem, correlacao);
        assertThat(correlacao.getFuture().get(5, TimeUnit.SECONDS).ack()).isTrue();
        assertThat(correlacao.getReturned()).isNull();
    }

    private long totalOutbox(long matriculaId, boolean apenasEnviados) {
        return contar("""
                select count(*) from academico.outbox_matriculas
                where payload ->> 'matriculaId' = ? and (not ? or enviado_em is not null)
                """, Long.toString(matriculaId), apenasEnviados);
    }

    private long totalHistorico(long matriculaId) {
        return contar("select count(*) from auditoria.eventos_matricula where matricula_id = ?", matriculaId);
    }

    private boolean erroPendente(long matriculaId, String motivo) {
        return contar("""
                select count(*) from academico.outbox_matriculas
                where payload ->> 'matriculaId' = ? and enviado_em is null and ultimo_erro = ?
                  and tentativas > 0 and proxima_tentativa_em > criado_em
                """, Long.toString(matriculaId), motivo) == 1;
    }

    private boolean auditado(UUID eventId) {
        return contar("select count(*) from auditoria.eventos_matricula where event_id = ?", eventId) == 1;
    }

    private long contar(String sql, Object... parametros) {
        return Objects.requireNonNull(jdbc.queryForObject(sql, Long.class, parametros));
    }

    private static void aguardar(String descricao, BooleanSupplier condicao) {
        EsperaTeste.ate(Duration.ofSeconds(30), descricao, condicao);
    }

    private enum MotivoEventoInvalido {
        VERSAO_DESCONHECIDA, JSON_MALFORMADO, DATA_INVALIDA, OFFSET_SEM_Z
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class RabbitConfiguration {

        @Bean
        CapturaDeSpans capturaDeSpans() {
            return new CapturaDeSpans();
        }

        @Bean
        @ServiceConnection
        RabbitMQContainer rabbitmq() {
            var container = new RabbitMQContainer("rabbitmq:4.3.8-management");
            container.withStartupTimeout(Duration.ofMinutes(2));
            container.addEnv("RABBITMQ_SERVER_ADDITIONAL_ERL_ARGS", "+S 2:2 +A 4");
            container.addEnv("RABBITMQ_CTL_ERL_ARGS", "+S 2:2");
            return container;
        }
    }

    private static final class CapturaDeSpans implements SpanProcessor {

        private final List<SpanData> finalizados = new CopyOnWriteArrayList<>();

        List<SpanData> doTrace(String traceId) {
            return finalizados.stream().filter(span -> span.getTraceId().equals(traceId)).toList();
        }

        @Override
        public void onStart(Context pai, ReadWriteSpan span) {
        }

        @Override
        public boolean isStartRequired() {
            return false;
        }

        @Override
        public void onEnd(ReadableSpan span) {
            finalizados.add(span.toSpanData());
        }

        @Override
        public boolean isEndRequired() {
            return true;
        }
    }
}
