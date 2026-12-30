package br.com.matriculas.academico.eventos;

public enum TipoEventoMatricula {

    CRIADA("MatriculaCriada", "matricula.criada.v1"),
    CONFIRMADA("MatriculaConfirmada", "matricula.confirmada.v1"),
    CANCELADA("MatriculaCancelada", "matricula.cancelada.v1");

    private final String eventType;
    private final String routingKey;

    TipoEventoMatricula(String eventType, String routingKey) {
        this.eventType = eventType;
        this.routingKey = routingKey;
    }

    String eventType() {
        return eventType;
    }

    String routingKey() {
        return routingKey;
    }
}
