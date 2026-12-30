package br.com.matriculas.app;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class MensageriaConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(MensageriaConfiguration.class);

    @Bean
    RabbitTemplateCustomizer registrarRetornosDoBroker() {
        return template -> template.setReturnsCallback(retorno -> {
            var propriedades = retorno.getMessage().getMessageProperties();
            LOG.atDebug().addKeyValue("eventId", propriedades.getMessageId())
                    .addKeyValue("correlationId", propriedades.getCorrelationId())
                    .addKeyValue("routingKey", retorno.getRoutingKey())
                    .addKeyValue("replyCode", retorno.getReplyCode()).log("RabbitMQ devolveu uma publicacao");
        });
    }
}
