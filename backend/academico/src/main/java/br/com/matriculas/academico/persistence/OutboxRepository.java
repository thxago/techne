package br.com.matriculas.academico.persistence;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Repository
public class OutboxRepository {

    private final JdbcTemplate jdbc;

    public OutboxRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void inserir(UUID eventId, String correlationId, String chave, String payload, @Nullable String traceparent) {
        jdbc.update("""
                insert into academico.outbox_matriculas (event_id, correlation_id, routing_key, payload, traceparent)
                values (?, ?, ?, cast(? as jsonb), ?)
                """, eventId, correlationId, chave, payload, traceparent);
    }

    public long contarPendentes() {
        return Objects.requireNonNull(jdbc.queryForObject("""
                select count(*) from academico.outbox_matriculas where enviado_em is null
                """, Long.class));
    }

    public Optional<Envio> bloquearProximo() {
        return jdbc.query("""
                select event_id, correlation_id, routing_key, payload, tentativas, traceparent
                from academico.outbox_matriculas
                where enviado_em is null and proxima_tentativa_em <= clock_timestamp()
                order by proxima_tentativa_em, criado_em, event_id
                limit 1 for update skip locked
                """, (rs, linha) -> new Envio(rs.getObject("event_id", UUID.class), rs.getString("correlation_id"),
                rs.getString("routing_key"), rs.getString("payload"), rs.getInt("tentativas"),
                rs.getString("traceparent"))).stream().findFirst();
    }

    public void marcarEnviado(UUID eventId) {
        jdbc.update("""
                update academico.outbox_matriculas
                set enviado_em = clock_timestamp(), tentativas = tentativas + 1, ultimo_erro = null
                where event_id = ?
                """, eventId);
    }

    public void reagendar(UUID eventId, long atrasoSegundos, String motivo) {
        jdbc.update("""
                update academico.outbox_matriculas
                set proxima_tentativa_em = clock_timestamp() + (? * interval '1 second'),
                    tentativas = tentativas + 1, ultimo_erro = ?
                where event_id = ?
                """, atrasoSegundos, motivo, eventId);
    }

    public record Envio(UUID eventId, String correlationId, String routingKey, String payload, int tentativas,
                        @Nullable String traceparent) {
    }
}
