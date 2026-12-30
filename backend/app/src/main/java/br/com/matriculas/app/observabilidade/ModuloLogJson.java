package br.com.matriculas.app.observabilidade;

import ch.qos.logback.classic.spi.ILoggingEvent;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

public final class ModuloLogJson implements StructuredLoggingJsonMembersCustomizer<ILoggingEvent> {

    @Override
    public void customize(JsonWriter.Members<ILoggingEvent> membros) {
        membros.add("module", evento -> {
            var logger = evento.getLoggerName();
            if (logger.startsWith("br.com.matriculas.academico.")) {
                return "academico";
            }
            if (logger.startsWith("br.com.matriculas.auditoria.")) {
                return "auditoria";
            }
            return "app";
        });
    }
}
