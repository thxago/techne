package br.com.matriculas.app;

import java.time.Duration;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.fail;

final class EsperaTeste {

    private static final Duration INTERVALO = Duration.ofMillis(50);

    private EsperaTeste() {
    }

    static void ate(Duration prazo, String descricao, BooleanSupplier condicao) {
        long limite = System.nanoTime() + prazo.toNanos();
        do {
            if (condicao.getAsBoolean()) {
                return;
            }
            long restante = limite - System.nanoTime();
            if (restante <= 0) {
                break;
            }
            try {
                Thread.sleep(Duration.ofNanos(Math.min(INTERVALO.toNanos(), restante)));
            } catch (InterruptedException erro) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Espera interrompida: " + descricao, erro);
            }
        } while (limite - System.nanoTime() > 0);
        fail("Condicao nao observada em %s: %s", prazo, descricao);
    }
}
