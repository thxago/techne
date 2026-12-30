package br.com.matriculas.app;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;

@TestConfiguration(proxyBeanMethods = false)
class PostgresTestConfiguration {

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer("postgres:17.12");
    }

    @Bean
    DynamicPropertyRegistrar credenciaisDeAvaliacao() {
        return registro -> {
            registro.add("matriculas.acesso.gestor", () -> SessaoTeste.SENHA_GESTOR);
            registro.add("matriculas.acesso.consulta", () -> SessaoTeste.SENHA_CONSULTA);
        };
    }
}
