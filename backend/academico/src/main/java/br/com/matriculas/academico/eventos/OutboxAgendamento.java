package br.com.matriculas.academico.eventos;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "matriculas.outbox.agendamento-habilitado", havingValue = "true", matchIfMissing = true)
class OutboxAgendamento {

    private final DespachanteOutbox despachante;

    OutboxAgendamento(DespachanteOutbox despachante) {
        this.despachante = despachante;
    }

    @Scheduled(fixedDelayString = "${matriculas.outbox.intervalo}")
    void despachar() {
        for (int i = 0; i < 10; i++) {
            if (despachante.despacharProximo() != DespachanteOutbox.Resultado.ENVIADO) {
                return;
            }
        }
    }
}
