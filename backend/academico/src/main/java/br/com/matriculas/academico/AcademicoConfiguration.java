package br.com.matriculas.academico;

import br.com.matriculas.academico.persistence.AlunoRepository;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration(proxyBeanMethods = false)
@ComponentScan(basePackageClasses = AcademicoConfiguration.class)
@EnableJpaRepositories(basePackageClasses = AlunoRepository.class)
public class AcademicoConfiguration {
}
