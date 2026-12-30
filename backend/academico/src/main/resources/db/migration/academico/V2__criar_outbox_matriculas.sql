CREATE TABLE academico.outbox_matriculas (
    event_id UUID PRIMARY KEY,
    correlation_id VARCHAR(128) NOT NULL,
    routing_key VARCHAR(64) NOT NULL,
    payload JSONB NOT NULL,
    criado_em TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    proxima_tentativa_em TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT clock_timestamp(),
    enviado_em TIMESTAMP WITH TIME ZONE,
    tentativas INTEGER NOT NULL DEFAULT 0 CHECK (tentativas >= 0),
    ultimo_erro VARCHAR(40)
);

CREATE INDEX idx_outbox_matriculas_pendentes
    ON academico.outbox_matriculas (proxima_tentativa_em, criado_em, event_id)
    WHERE enviado_em IS NULL;
