package br.com.matriculas.academico.persistence;

import br.com.matriculas.academico.domain.Aluno;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AlunoRepository extends JpaRepository<Aluno, Long> {
}
