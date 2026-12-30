package br.com.matriculas.academico.persistence;

import br.com.matriculas.academico.domain.Matricula;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MatriculaRepository extends JpaRepository<Matricula, Long> {

    List<Matricula> findAllByAlunoIdOrderByIdAsc(Long alunoId);

    List<Matricula> findAllByTurmaIdOrderByIdAsc(Long turmaId);

    boolean existsByAlunoIdAndTurmaId(Long alunoId, Long turmaId);

    boolean existsByAlunoId(Long alunoId);

    boolean existsByTurmaId(Long turmaId);

    @Query("select m.turma.id from Matricula m where m.id = :id")
    Optional<Long> findTurmaIdById(@Param("id") Long id);

    @Query("""
            select count(m)
            from Matricula m
            where m.turma.id = :turmaId
              and m.status = br.com.matriculas.academico.domain.StatusMatricula.CONFIRMADA
            """)
    long countConfirmadasPorTurma(@Param("turmaId") Long turmaId);

    static boolean violaUnicidadeDoPar(DataIntegrityViolationException erro) {
        return erro.getCause() instanceof ConstraintViolationException violacao
                && "uk_matriculas_aluno_turma".equals(violacao.getConstraintName());
    }
}
