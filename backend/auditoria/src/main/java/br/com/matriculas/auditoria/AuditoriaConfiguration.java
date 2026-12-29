package br.com.matriculas.auditoria;

import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ComponentScan(basePackageClasses = AuditoriaConfiguration.class)
public class AuditoriaConfiguration {
}
