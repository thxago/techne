package br.com.matriculas.academico.persistence;

import br.com.matriculas.academico.domain.Matricula;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface MatriculaRepository extends JpaRepository<Matricula, Long> {

    List<Matricula> findAllByAlunoId(Long alunoId);

    List<Matricula> findAllByTurmaId(Long turmaId);

    boolean existsByAlunoId(Long alunoId);

    boolean existsByTurmaId(Long turmaId);

    @Query("""
            select count(m)
            from Matricula m
            where m.turma.id = :turmaId
              and m.status = br.com.matriculas.academico.domain.StatusMatricula.CONFIRMADA
            """)
    long countConfirmadasPorTurma(@Param("turmaId") Long turmaId);
}
