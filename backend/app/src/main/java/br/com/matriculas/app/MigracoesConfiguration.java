package br.com.matriculas.app;

import org.flywaydb.core.Flyway;
import org.springframework.boot.flyway.autoconfigure.FlywayMigrationStrategy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

@Configuration(proxyBeanMethods = false)
class MigracoesConfiguration {

    @Bean
    FlywayMigrationStrategy migrarContextos(DataSource dataSource) {
        return academico -> {
            academico.migrate();
            Flyway.configure()
                    .dataSource(dataSource)
                    .defaultSchema("auditoria")
                    .locations("classpath:db/migration/auditoria")
                    .load()
                    .migrate();
        };
    }
}
