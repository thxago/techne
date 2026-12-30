package br.com.matriculas.auditoria.mensageria;

import tools.jackson.databind.annotation.JsonDeserialize;
import tools.jackson.databind.util.StdConverter;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

record EventoMatriculaV1(UUID eventId, String eventType, int version,
                         @JsonDeserialize(converter = InstanteUtc.class) Instant occurredAt,
                         long matriculaId, long alunoId, long turmaId, String status, String correlationId) {

    private static final Pattern CORRELACAO_VALIDA = Pattern.compile("[A-Za-z0-9._-]{1,128}");

    EventoMatriculaV1 {
        if (eventId == null || version != 1 || matriculaId <= 0 || alunoId <= 0 || turmaId <= 0
                || occurredAt == null || !correlacaoValida(correlationId)) {
            throw new IllegalArgumentException("Envelope de evento invalido");
        }
        var estadoEsperado = switch (eventType) {
            case "MatriculaCriada" -> "PENDENTE";
            case "MatriculaConfirmada" -> "CONFIRMADA";
            case "MatriculaCancelada" -> "CANCELADA";
            case null, default -> throw new IllegalArgumentException("Tipo de evento desconhecido");
        };
        if (!estadoEsperado.equals(status)) {
            throw new IllegalArgumentException("Estado incompativel com o evento");
        }
    }

    static boolean correlacaoValida(String valor) {
        return valor != null && CORRELACAO_VALIDA.matcher(valor).matches();
    }

    static final class InstanteUtc extends StdConverter<String, Instant> {

        @Override
        public Instant convert(String valor) {
            if (!valor.endsWith("Z")) {
                throw new IllegalArgumentException("occurredAt deve estar em UTC com sufixo Z");
            }
            return Instant.parse(valor);
        }
    }
}
