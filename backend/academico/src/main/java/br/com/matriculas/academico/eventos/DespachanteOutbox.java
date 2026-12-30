package br.com.matriculas.academico.eventos;

import br.com.matriculas.academico.persistence.OutboxRepository;
import br.com.matriculas.academico.persistence.OutboxRepository.Envio;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.Meter.MeterProvider;
import io.micrometer.core.instrument.MeterRegistry;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Service
public class DespachanteOutbox {

    private static final Logger LOG = LoggerFactory.getLogger(DespachanteOutbox.class);

    private final OutboxRepository outbox;
    private final RabbitTemplate rabbit;
    private final String exchange;
    private final MeterProvider<Counter> falhas;
    private final RastreamentoOutbox rastreamento;

    DespachanteOutbox(OutboxRepository outbox, RabbitTemplate rabbit, MeterRegistry metricas,
                      @Value("${matriculas.mensageria.exchange}") String exchange, RastreamentoOutbox rastreamento) {
        this.outbox = outbox;
        this.rabbit = rabbit;
        this.exchange = exchange;
        this.rastreamento = rastreamento;
        this.falhas = Counter.builder("matriculas.mensageria.falhas").tag("etapa", "publicacao")
                .description("Falhas de publicacao ou consumo de eventos de matricula").withRegistry(metricas);
        Gauge.builder("matriculas.outbox.pendentes", outbox, DespachanteOutbox::pendencias)
                .description("Eventos ainda nao marcados como enviados na outbox").register(metricas);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Resultado despacharProximo() {
        var proximo = outbox.bloquearProximo();
        if (proximo.isEmpty()) {
            return Resultado.SEM_PENDENCIA;
        }
        var envio = proximo.get();
        var contexto = MDC.getCopyOfContextMap();
        MDC.put("correlationId", envio.correlationId());
        MDC.put("eventId", envio.eventId().toString());
        var span = rastreamento.publicacao(envio.traceparent());
        try {
            var resultado = despachar(envio, rastreamento.cabecalho(span));
            span.tag("matriculas.resultado", resultado.name());
            return resultado;
        } finally {
            span.end();
            MDC.setContextMap(contexto);
        }
    }

    private Resultado despachar(Envio envio, @Nullable String traceparent) {
        var publicacao = publicar(envio, traceparent);
        if (publicacao == Publicacao.CONFIRMADA) {
            outbox.marcarEnviado(envio.eventId());
            LOG.atInfo().addKeyValue("routingKey", envio.routingKey())
                    .log("Publicacao da outbox confirmada pelo broker");
            return Resultado.ENVIADO;
        }
        falhas.withTag("motivo", publicacao.name()).increment();
        long atraso = Math.min(60, 1L << Math.min(envio.tentativas(), 6));
        outbox.reagendar(envio.eventId(), atraso, publicacao.name());
        LOG.atWarn().addKeyValue("motivo", publicacao.name()).addKeyValue("atrasoSegundos", atraso)
                .log("Publicacao da outbox reagendada");
        return Resultado.REAGENDADO;
    }

    private static double pendencias(OutboxRepository outbox) {
        try {
            return outbox.contarPendentes();
        } catch (DataAccessException erro) {
            return Double.NaN;
        }
    }

    private Publicacao publicar(Envio envio, @Nullable String traceparent) {
        var mensagem = MessageBuilder.withBody(envio.payload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(envio.eventId().toString())
                .setCorrelationId(envio.correlationId());
        if (traceparent != null) {
            mensagem.setHeader(RastreamentoOutbox.TRACEPARENT, traceparent);
        }
        var correlacao = new CorrelationData();
        try {
            rabbit.send(exchange, envio.routingKey(), mensagem.build(), correlacao);
            var confirmacao = correlacao.getFuture().get(3, TimeUnit.SECONDS);
            if (correlacao.getReturned() != null) {
                return Publicacao.NAO_ROTEADA;
            }
            return confirmacao.ack() ? Publicacao.CONFIRMADA : Publicacao.NACK;
        } catch (TimeoutException erro) {
            return Publicacao.CONFIRMACAO_EXPIRADA;
        } catch (AmqpException | ExecutionException erro) {
            return Publicacao.FALHA_ENVIO;
        } catch (InterruptedException erro) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Publicacao interrompida", erro);
        }
    }

    public enum Resultado {
        SEM_PENDENCIA, ENVIADO, REAGENDADO
    }

    private enum Publicacao {
        CONFIRMADA, NAO_ROTEADA, NACK, CONFIRMACAO_EXPIRADA, FALHA_ENVIO
    }
}
