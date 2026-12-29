package br.com.matriculas.app;

import br.com.matriculas.academico.AcademicoConfiguration;
import br.com.matriculas.auditoria.AuditoriaConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

@SpringBootApplication
@Import({AcademicoConfiguration.class, AuditoriaConfiguration.class})
public class MatriculasApplication {

    public static void main(String[] args) {
        SpringApplication.run(MatriculasApplication.class, args);
    }
}
