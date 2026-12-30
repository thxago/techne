package br.com.matriculas.auditoria.mensageria;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Meter.MeterProvider;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.core.retry.RetryException;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.RecoverableDataAccessException;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.UUID;

@Component
class ConsumidorMatriculas {

    private static final Logger LOG = LoggerFactory.getLogger(ConsumidorMatriculas.class);
    private final RetryTemplate retry = new RetryTemplate(RetryPolicy.builder()
            .includes(TransientDataAccessException.class, RecoverableDataAccessException.class,
                    DataAccessResourceFailureException.class, CannotCreateTransactionException.class)
            .maxRetries(2)
            .delay(Duration.ofMillis(200))
            .multiplier(2)
            .maxDelay(Duration.ofMillis(400))
            .build());

    private final HistoricoMatriculas historico;
    private final JsonMapper json;
    private final MeterProvider<Counter> falhas;

    ConsumidorMatriculas(HistoricoMatriculas historico, JsonMapper json, MeterRegistry metricas) {
        this.historico = historico;
        this.json = json;
        this.falhas = Counter.builder("matriculas.mensageria.falhas").tag("etapa", "consumo")
                .description("Falhas de publicacao ou consumo de eventos de matricula").withRegistry(metricas);
    }

    @RabbitListener(queues = TopologiaAuditoria.FILA)
    void receber(Message mensagem) {
        var contexto = MDC.getCopyOfContextMap();
        try {
            usarCabecalhosValidos(mensagem.getMessageProperties());
            var evento = lerEvento(mensagem);
            MDC.put("correlationId", evento.correlationId());
            MDC.put("eventId", evento.eventId().toString());
            var inserido = retry.execute(() -> historico.registrar(evento));
            LOG.atInfo().addKeyValue("eventType", evento.eventType())
                    .addKeyValue("duplicado", !Boolean.TRUE.equals(inserido))
                    .log("Entrega de matricula processada pela auditoria");
        } catch (RetryException erro) {
            throw rejeitar(MotivoRejeicao.FALHA_PERSISTENCIA, "Falha ao persistir evento de matricula");
        } finally {
            MDC.setContextMap(contexto);
        }
    }

    private EventoMatriculaV1 lerEvento(Message mensagem) {
        try {
            var evento = json.readValue(mensagem.getBody(), EventoMatriculaV1.class);
            if (evento == null) {
                throw new IllegalArgumentException("Envelope de evento ausente");
            }
            return evento;
        } catch (JacksonException | IllegalArgumentException erro) {
            throw rejeitar(MotivoRejeicao.EVENTO_INVALIDO, "Evento de matricula invalido para o contrato v1");
        }
    }

    private static void usarCabecalhosValidos(MessageProperties propriedades) {
        MDC.remove("eventId");
        MDC.remove("correlationId");
        var correlationId = propriedades.getCorrelationId();
        if (EventoMatriculaV1.correlacaoValida(correlationId)) {
            MDC.put("correlationId", correlationId);
        }
        var messageId = propriedades.getMessageId();
        if (messageId == null || messageId.length() != 36) {
            return;
        }
        try {
            var eventId = UUID.fromString(messageId).toString();
            if (eventId.equalsIgnoreCase(messageId)) {
                MDC.put("eventId", eventId);
            }
        } catch (IllegalArgumentException ignorado) {
            // O identificador AMQP invalido nao deve entrar no log.
        }
    }

    private AmqpRejectAndDontRequeueException rejeitar(MotivoRejeicao motivo, String detalhe) {
        falhas.withTag("motivo", motivo.name()).increment();
        LOG.atWarn().addKeyValue("motivo", motivo.name()).log("Entrega de matricula rejeitada para DLQ");
        return new AmqpRejectAndDontRequeueException(detalhe);
    }

    private enum MotivoRejeicao {
        EVENTO_INVALIDO, FALHA_PERSISTENCIA
    }
}
