package br.com.matriculas.academico.eventos;

import br.com.matriculas.academico.domain.Matricula;
import br.com.matriculas.academico.domain.StatusMatricula;
import br.com.matriculas.academico.persistence.OutboxRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class RegistroOutbox {

    private static final Logger LOG = LoggerFactory.getLogger(RegistroOutbox.class);
    private static final Pattern CORRELACAO_VALIDA = Pattern.compile("[A-Za-z0-9._-]{1,128}");

    private final OutboxRepository outbox;
    private final JsonMapper json;
    private final Counter confirmacoes;
    private final RastreamentoOutbox rastreamento;

    RegistroOutbox(OutboxRepository outbox, JsonMapper json, MeterRegistry metricas, RastreamentoOutbox rastreamento) {
        this.outbox = outbox;
        this.json = json;
        this.rastreamento = rastreamento;
        this.confirmacoes = Counter.builder("matriculas.confirmacoes")
                .description("Transicoes efetivas para CONFIRMADA com commit").register(metricas);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void registrar(TipoEventoMatricula tipo, Matricula matricula) {
        var eventId = UUID.randomUUID();
        var doContexto = MDC.get("correlationId");
        var correlationId = doContexto != null && CORRELACAO_VALIDA.matcher(doContexto).matches()
                ? doContexto : eventId.toString();
        var evento = new EventoMatriculaV1(eventId, tipo.eventType(), 1, Instant.now().toString(),
                matricula.getId(), matricula.getAluno().getId(), matricula.getTurma().getId(),
                matricula.getStatus(), correlationId);
        outbox.inserir(eventId, correlationId, tipo.routingKey(), json.writeValueAsString(evento),
                rastreamento.capturarPai());
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                registrarMudanca(tipo, evento);
            }
        });
    }

    private void registrarMudanca(TipoEventoMatricula tipo, EventoMatriculaV1 evento) {
        if (tipo == TipoEventoMatricula.CONFIRMADA) {
            confirmacoes.increment();
        }
        var contexto = MDC.getCopyOfContextMap();
        MDC.put("correlationId", evento.correlationId());
        MDC.put("eventId", evento.eventId().toString());
        try {
            LOG.atInfo().addKeyValue("eventType", evento.eventType())
                    .log("Mudanca de matricula persistida na outbox");
        } finally {
            MDC.setContextMap(contexto);
        }
    }

    private record EventoMatriculaV1(UUID eventId, String eventType, int version, String occurredAt,
                                     long matriculaId, long alunoId, long turmaId, StatusMatricula status,
                                     String correlationId) {
    }
}
