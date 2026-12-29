package br.com.matriculas.academico.persistence;

import br.com.matriculas.academico.domain.Curso;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CursoRepository extends JpaRepository<Curso, Long> {
}
