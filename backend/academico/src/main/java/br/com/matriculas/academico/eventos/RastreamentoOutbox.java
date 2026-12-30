package br.com.matriculas.academico.eventos;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.util.HashMap;

@Component
class RastreamentoOutbox {

    static final String TRACEPARENT = "traceparent";

    private final ObjectProvider<Tracer> tracers;
    private final ObjectProvider<Propagator> propagadores;

    RastreamentoOutbox(ObjectProvider<Tracer> tracers, ObjectProvider<Propagator> propagadores) {
        this.tracers = tracers;
        this.propagadores = propagadores;
    }

    @Nullable String capturarPai() {
        var tracer = tracers.getIfAvailable();
        return tracer == null ? null : cabecalho(tracer.currentSpan());
    }

    Span publicacao(@Nullable String pai) {
        var tracer = tracers.getIfAvailable();
        var propagador = propagadores.getIfAvailable();
        if (tracer == null || propagador == null) {
            return Span.NOOP;
        }
        var span = pai == null ? tracer.spanBuilder().setNoParent()
                : propagador.extract(pai, (valor, chave) -> TRACEPARENT.equals(chave) ? valor : null);
        return span.name("matriculas.publicar").kind(Span.Kind.PRODUCER).tag("messaging.system", "rabbitmq").start();
    }

    @Nullable String cabecalho(@Nullable Span span) {
        var propagador = propagadores.getIfAvailable();
        if (span == null || span == Span.NOOP || propagador == null) {
            return null;
        }
        var carrier = new HashMap<String, String>();
        propagador.inject(span.context(), carrier, (destino, chave, valor) -> {
            if (TRACEPARENT.equals(chave)) {
                assert destino != null;
                destino.put(chave, valor);
            }
        });
        return carrier.get(TRACEPARENT);
    }
}
