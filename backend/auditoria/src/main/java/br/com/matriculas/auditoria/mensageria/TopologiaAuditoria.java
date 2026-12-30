package br.com.matriculas.auditoria.mensageria;

import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class TopologiaAuditoria {

    static final String FILA = "auditoria.matriculas.v1";
    private static final String EXCHANGE_FALHAS = "auditoria.falhas";
    private static final String CHAVE_FALHA = "matricula.falha.v1";
    private static final String DLQ = "auditoria.matriculas.dlq";

    @Bean
    Declarables topologiaMatriculas(@Value("${matriculas.mensageria.exchange}") String nomeExchange) {
        var eventos = new TopicExchange(nomeExchange, true, false);
        var falhas = new DirectExchange(EXCHANGE_FALHAS, true, false);
        var fila = QueueBuilder.durable(FILA)
                .deadLetterExchange(EXCHANGE_FALHAS)
                .deadLetterRoutingKey(CHAVE_FALHA)
                .build();
        var dlq = QueueBuilder.durable(DLQ).build();
        return new Declarables(eventos, falhas, fila, dlq,
                BindingBuilder.bind(fila).to(eventos).with("matricula.criada.v1"),
                BindingBuilder.bind(fila).to(eventos).with("matricula.confirmada.v1"),
                BindingBuilder.bind(fila).to(eventos).with("matricula.cancelada.v1"),
                BindingBuilder.bind(dlq).to(falhas).with(CHAVE_FALHA));
    }
}
