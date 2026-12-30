package br.com.matriculas.app.observabilidade;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;
import java.sql.SQLException;

@Configuration(proxyBeanMethods = false)
class SaudeBancoConfiguration {

    @Bean
    HealthIndicator dbHealthIndicator(DataSource banco) {
        return () -> {
            try (var conexao = banco.getConnection()) {
                // JDBC usa segundos; zero aguardaria indefinidamente por um banco sem resposta.
                return conexao.isValid(2) ? Health.up().build() : Health.down().build();
            } catch (SQLException erro) {
                return Health.down().build();
            }
        };
    }
}
