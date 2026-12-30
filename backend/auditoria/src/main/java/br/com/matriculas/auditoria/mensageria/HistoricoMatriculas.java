package br.com.matriculas.auditoria.mensageria;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneOffset;

@Service
class HistoricoMatriculas {

    private final JdbcTemplate jdbc;

    HistoricoMatriculas(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public boolean registrar(EventoMatriculaV1 evento) {
        return jdbc.update("""
                insert into auditoria.eventos_matricula
                    (event_id, event_type, version, ocorrido_em, matricula_id, aluno_id, turma_id, status, correlation_id)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (event_id) do nothing
                """, evento.eventId(), evento.eventType(), evento.version(),
                evento.occurredAt().atOffset(ZoneOffset.UTC),
                evento.matriculaId(), evento.alunoId(), evento.turmaId(), evento.status(), evento.correlationId()) == 1;
    }
}
