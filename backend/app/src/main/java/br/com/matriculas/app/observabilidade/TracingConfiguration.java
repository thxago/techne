package br.com.matriculas.app.observabilidade;

import io.micrometer.common.KeyValues;
import io.micrometer.observation.ObservationPredicate;
import org.jspecify.annotations.NonNull;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.DefaultServerRequestObservationConvention;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.http.server.observation.ServerRequestObservationConvention;

@Configuration(proxyBeanMethods = false)
class TracingConfiguration {

    @Bean
    ServerRequestObservationConvention requisicaoSemUrlBruta() {
        return new DefaultServerRequestObservationConvention() {
            @Override
            public @NonNull KeyValues getHighCardinalityKeyValues(@NonNull ServerRequestObservationContext context) {
                return KeyValues.empty();
            }
        };
    }

    @Bean
    ObservationPredicate ignorarDetalhesDaAutenticacao() {
        return (nome, contexto) -> !nome.startsWith("spring.security.");
    }
}
