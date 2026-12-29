package br.com.matriculas.academico.persistence;

import br.com.matriculas.academico.domain.Disciplina;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DisciplinaRepository extends JpaRepository<Disciplina, Long> {

    boolean existsByCursoId(Long cursoId);
}
