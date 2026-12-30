package br.com.matriculas.academico.eventos;

import br.com.matriculas.academico.persistence.OutboxRepository;
import br.com.matriculas.academico.persistence.OutboxRepository.Envio;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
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

    public DespachanteOutbox(OutboxRepository outbox, RabbitTemplate rabbit,
                             @Value("${matriculas.mensageria.exchange}") String exchange) {
        this.outbox = outbox;
        this.rabbit = rabbit;
        this.exchange = exchange;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Resultado despacharProximo() {
        var proximo = outbox.bloquearProximo();
        if (proximo.isEmpty()) {
            return Resultado.SEM_PENDENCIA;
        }
        var envio = proximo.get();
        var publicacao = publicar(envio);
        if (publicacao == Publicacao.CONFIRMADA) {
            outbox.marcarEnviado(envio.eventId());
            LOG.atInfo().addKeyValue("eventId", envio.eventId()).addKeyValue("correlationId", envio.correlationId())
                    .addKeyValue("routingKey", envio.routingKey()).log("Publicacao da outbox confirmada pelo broker");
            return Resultado.ENVIADO;
        }
        long atraso = Math.min(60, 1L << Math.min(envio.tentativas(), 6));
        outbox.reagendar(envio.eventId(), atraso, publicacao.name());
        LOG.atWarn().addKeyValue("eventId", envio.eventId()).addKeyValue("correlationId", envio.correlationId())
                .addKeyValue("motivo", publicacao).addKeyValue("atrasoSegundos", atraso)
                .log("Publicacao da outbox reagendada");
        return Resultado.REAGENDADO;
    }

    private Publicacao publicar(Envio envio) {
        var mensagem = MessageBuilder.withBody(envio.payload().getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding(StandardCharsets.UTF_8.name())
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .setMessageId(envio.eventId().toString())
                .setCorrelationId(envio.correlationId())
                .build();
        var correlacao = new CorrelationData();
        try {
            rabbit.send(exchange, envio.routingKey(), mensagem, correlacao);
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
