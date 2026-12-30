CREATE TABLE auditoria.eventos_matricula (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(40) NOT NULL,
    version INTEGER NOT NULL,
    ocorrido_em TIMESTAMP WITH TIME ZONE NOT NULL,
    recebido_em TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    matricula_id BIGINT NOT NULL,
    aluno_id BIGINT NOT NULL,
    turma_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL,
    correlation_id VARCHAR(128) NOT NULL
);

CREATE INDEX idx_eventos_matricula_historico
    ON auditoria.eventos_matricula (matricula_id, ocorrido_em, event_id);
