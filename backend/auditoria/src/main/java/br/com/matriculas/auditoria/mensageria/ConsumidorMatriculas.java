package br.com.matriculas.auditoria.mensageria;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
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

    ConsumidorMatriculas(HistoricoMatriculas historico, JsonMapper json) {
        this.historico = historico;
        this.json = json;
    }

    @RabbitListener(queues = TopologiaAuditoria.FILA)
    void receber(Message mensagem) {
        EventoMatriculaV1 evento;
        try {
            evento = json.readValue(mensagem.getBody(), EventoMatriculaV1.class);
            if (evento == null) {
                throw new IllegalArgumentException("Envelope de evento ausente");
            }
        } catch (JacksonException | IllegalArgumentException erro) {
            LOG.warn("Evento de matricula invalido para o contrato v1; encaminhando para DLQ");
            throw new AmqpRejectAndDontRequeueException("Evento de matricula invalido");
        }

        try {
            var inserido = retry.execute(() -> historico.registrar(evento));
            LOG.atInfo().addKeyValue("eventId", evento.eventId()).addKeyValue("correlationId", evento.correlationId())
                    .addKeyValue("eventType", evento.eventType()).addKeyValue("duplicado", !Boolean.TRUE.equals(inserido))
                    .log("Entrega de matricula processada pela auditoria");
        } catch (RetryException erro) {
            LOG.atWarn().addKeyValue("eventId", evento.eventId()).addKeyValue("correlationId", evento.correlationId())
                    .log("Auditoria de matricula falhou; encaminhando para DLQ");
            throw new AmqpRejectAndDontRequeueException("Falha ao persistir evento de matricula");
        }
    }
}
