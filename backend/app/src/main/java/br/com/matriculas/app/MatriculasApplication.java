package br.com.matriculas.app;

import br.com.matriculas.academico.AcademicoConfiguration;
import br.com.matriculas.auditoria.AuditoriaConfiguration;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({AcademicoConfiguration.class, AuditoriaConfiguration.class})
@OpenAPIDefinition(info = @Info(title = "Sistema academico de matriculas", version = "v1"))
public class MatriculasApplication {

    public static void main(String[] args) {
        SpringApplication.run(MatriculasApplication.class, args);
    }
}
