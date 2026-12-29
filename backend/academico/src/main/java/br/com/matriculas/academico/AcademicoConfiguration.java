package br.com.matriculas.academico;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ComponentScan(basePackageClasses = AcademicoConfiguration.class)
public class AcademicoConfiguration {
}
